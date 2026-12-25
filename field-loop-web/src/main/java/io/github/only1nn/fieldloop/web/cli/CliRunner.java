package io.github.only1nn.fieldloop.web.cli;

import io.github.only1nn.fieldloop.core.engine.ExtractionPipeline;
import io.github.only1nn.fieldloop.core.engine.TargetedRepairPolicy;
import io.github.only1nn.fieldloop.core.engine.VerificationEngine;
import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractionOutcome;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import io.github.only1nn.fieldloop.eval.DatasetLoader;
import io.github.only1nn.fieldloop.eval.EvalJson;
import io.github.only1nn.fieldloop.eval.EvalRunner;
import io.github.only1nn.fieldloop.eval.PathResourceSource;
import io.github.only1nn.fieldloop.eval.ReplayExtractor;
import io.github.only1nn.fieldloop.eval.gate.GateConfig;
import io.github.only1nn.fieldloop.eval.gate.GateConfigLoader;
import io.github.only1nn.fieldloop.eval.model.DatasetDocument;
import io.github.only1nn.fieldloop.eval.model.EvaluationDataset;
import io.github.only1nn.fieldloop.eval.report.EvalReport;
import io.github.only1nn.fieldloop.eval.report.ReportFiles;
import io.github.only1nn.fieldloop.eval.report.ReportRenderer;
import io.github.only1nn.fieldloop.eval.report.ReportWriter;
import io.github.only1nn.fieldloop.web.bank.BankStatementRules;
import io.github.only1nn.fieldloop.web.bank.BankStatementSchema;
import io.github.only1nn.fieldloop.web.extraction.BankDataset;
import io.github.only1nn.fieldloop.web.extraction.ExtractionMode;
import io.github.only1nn.fieldloop.web.extraction.WebExtractors;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 描述：命令行入口（不启动 Web 容器、不写数据库）：extract 输出单文档完整结果；eval 离线评测/门禁并按报告退出码返回。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public class CliRunner {

    private static final int DEFAULT_MAX_REPAIR_ATTEMPTS = 2;

    /**
     * 描述：执行 CLI；返回 0 表示成功/门禁通过，1 表示抽取未通过或门禁失败，2 表示参数/配置/读写错误。
     */
    public int run(String[] args) {
        if (args == null || args.length == 0) {
            usage();
            return 2;
        }
        try {
            return switch (args[0]) {
                case "extract" -> runExtract(parseOptions(args, Set.of("--document", "--mode")));
                case "eval" -> runEval(parseOptions(args, Set.of("--dataset", "--mode", "--report")));
                default -> {
                    System.err.println("未知子命令：" + args[0]);
                    usage();
                    yield 2;
                }
            };
        } catch (IllegalArgumentException | IllegalStateException ex) {
            System.err.println("错误：" + ex.getMessage());
            return 2;
        } catch (IOException ex) {
            System.err.println("读写文件失败：" + ex.getMessage());
            return 2;
        }
    }

    /**
     * 描述：extract --document <path> [--mode replay|live]：输出 outcome 的格式化 JSON 到 stdout。
     */
    private int runExtract(Map<String, String> options) throws IOException {
        String documentArg = options.get("--document");
        if (documentArg == null || documentArg.isBlank()) {
            throw new IllegalArgumentException("extract 需要 --document <path>");
        }
        Path documentPath = Path.of(documentArg);
        if (!Files.isRegularFile(documentPath)) {
            throw new IllegalArgumentException("文档不存在或不是普通文件：" + documentPath);
        }
        ExtractionMode mode = ExtractionMode.from(options.getOrDefault("--mode", "replay"));
        String content = Files.readString(documentPath, StandardCharsets.UTF_8);
        if (content.isBlank()) {
            throw new IllegalArgumentException("文档内容不能为空");
        }
        BankDataset dataset = new BankDataset();
        ExtractionSchema schema = dataset.schema();
        List<BusinessRule> rules = dataset.rules();
        StructuredExtractor extractor;
        String documentId;
        if (mode == ExtractionMode.LIVE) {
            extractor = WebExtractors.liveFromEnv();
            documentId = "cli-" + UUID.randomUUID();
        } else {
            DatasetDocument sample = dataset.findReplaySample(content)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "replay 模式仅支持内置数据集样例原文；自定义文档请使用 --mode live"));
            extractor = dataset.replayExtractor(sample);
            documentId = sample.documentId();
        }
        String filename = documentPath.getFileName().toString();
        DocumentInput input = new DocumentInput(documentId, filename, "text/plain", content);
        ExtractionOutcome outcome = new ExtractionPipeline(
                extractor,
                new VerificationEngine(rules),
                new TargetedRepairPolicy(rules),
                DEFAULT_MAX_REPAIR_ATTEMPTS).run(schema, input);
        System.out.println(EvalJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(outcome));
        return outcome.status() == ExtractionOutcome.Status.PASS
                || outcome.status() == ExtractionOutcome.Status.REPAIRED ? 0 : 1;
    }

    /**
     * 描述：eval --dataset <dir> [--mode replay|live] [--report <json-path>]：打印 Markdown 报告并落盘 JSON/Markdown，退出码跟随门禁。
     */
    private int runEval(Map<String, String> options) throws IOException {
        String datasetArg = options.get("--dataset");
        if (datasetArg == null || datasetArg.isBlank()) {
            throw new IllegalArgumentException("eval 需要 --dataset <dir>");
        }
        Path datasetDir = Path.of(datasetArg);
        if (!Files.isDirectory(datasetDir)) {
            throw new IllegalArgumentException("数据集目录不存在：" + datasetDir);
        }
        ExtractionMode mode = ExtractionMode.from(options.getOrDefault("--mode", "replay"));
        BankDataset bankDataset = new BankDataset();
        ExtractionSchema schema = bankDataset.schema();
        List<BusinessRule> rules = bankDataset.rules();
        PathResourceSource source = new PathResourceSource(datasetDir);
        EvaluationDataset dataset = new DatasetLoader().load(source, schema);
        GateConfig gate = new GateConfigLoader().load(source, "gate.json");
        StructuredExtractor extractor = mode == ExtractionMode.LIVE
                ? WebExtractors.liveFromEnv()
                : new ReplayExtractor(schema, dataset);

        EvalReport report = new EvalRunner().run(dataset, schema, rules, extractor, gate.maxRepairAttempts(), gate);
        Path reportJson = options.containsKey("--report")
                ? Path.of(options.get("--report"))
                : Path.of("target", "eval-report", "bank-statement-v1-report.json");
        ReportFiles files = new ReportWriter().write(report, reportJson);
        System.out.println(ReportRenderer.toMarkdown(report));
        System.out.println("报告已写入：" + files.json() + " / " + files.markdown());
        return report.gate().passed() ? 0 : 1;
    }

    private static Map<String, String> parseOptions(String[] args, Set<String> allowed) {
        Map<String, String> options = new LinkedHashMap<>();
        int index = 1;
        while (index < args.length) {
            String option = args[index];
            if (!allowed.contains(option)) {
                throw new IllegalArgumentException("不支持的参数：" + option);
            }
            if (index + 1 >= args.length) {
                throw new IllegalArgumentException("参数缺少取值：" + option);
            }
            if (options.containsKey(option)) {
                throw new IllegalArgumentException("参数重复：" + option);
            }
            options.put(option, args[index + 1]);
            index += 2;
        }
        return options;
    }

    private static void usage() {
        System.err.println("用法：");
        System.err.println("  extract --document <path> [--mode replay|live]");
        System.err.println("  eval --dataset <dir> [--mode replay|live] [--report <json-path>]");
    }
}
