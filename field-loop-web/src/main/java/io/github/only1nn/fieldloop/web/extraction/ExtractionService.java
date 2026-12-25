package io.github.only1nn.fieldloop.web.extraction;

import io.github.only1nn.fieldloop.core.engine.ExtractionPipeline;
import io.github.only1nn.fieldloop.core.engine.TargetedRepairPolicy;
import io.github.only1nn.fieldloop.core.engine.VerificationEngine;
import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractionOutcome;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import io.github.only1nn.fieldloop.eval.EvalJson;
import io.github.only1nn.fieldloop.eval.model.DatasetDocument;
import io.github.only1nn.fieldloop.web.config.LiveModelProperties;
import io.github.only1nn.fieldloop.web.persistence.DocumentRecord;
import io.github.only1nn.fieldloop.web.persistence.DocumentRepository;
import io.github.only1nn.fieldloop.web.persistence.ExtractionRunRecord;
import io.github.only1nn.fieldloop.web.persistence.ExtractionRunRepository;
import io.github.only1nn.fieldloop.web.persistence.RecentRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 描述：Web 应用的抽取应用服务：校验输入、选择 replay/live 抽取器、运行 core 流水线、保存文档与运行记录并组装只读视图。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
@Service
public class ExtractionService {

    public static final int MAX_CONTENT_CHARS = 200_000;
    private static final int MAX_PAGE_SIZE = 50;
    private static final Logger log = LoggerFactory.getLogger(ExtractionService.class);

    private final BankDataset dataset;
    private final DocumentRepository documentRepository;
    private final ExtractionRunRepository runRepository;
    private final int maxRepairAttempts;
    private final LiveModelProperties liveModelProperties;

    @Autowired
    public ExtractionService(BankDataset dataset,
                             DocumentRepository documentRepository,
                             ExtractionRunRepository runRepository,
                             @Value("${field-loop.max-repair-attempts:2}") int maxRepairAttempts,
                             LiveModelProperties liveModelProperties) {
        this.dataset = Objects.requireNonNull(dataset, "dataset");
        this.documentRepository = Objects.requireNonNull(documentRepository, "documentRepository");
        this.runRepository = Objects.requireNonNull(runRepository, "runRepository");
        if (maxRepairAttempts < 0) {
            throw new IllegalArgumentException("field-loop.max-repair-attempts 不能为负数");
        }
        this.maxRepairAttempts = maxRepairAttempts;
        this.liveModelProperties = Objects.requireNonNull(liveModelProperties, "liveModelProperties");
    }

    /**
     * 描述：测试用便捷构造器（显式修复轮数，live 配置使用默认值）。
     */
    public ExtractionService(BankDataset dataset, DocumentRepository documentRepository,
                             ExtractionRunRepository runRepository, int maxRepairAttempts) {
        this(dataset, documentRepository, runRepository, maxRepairAttempts, new LiveModelProperties());
    }

    /**
     * 描述：测试用便捷构造器（默认最多 2 轮修复）。
     */
    public ExtractionService(BankDataset dataset, DocumentRepository documentRepository, ExtractionRunRepository runRepository) {
        this(dataset, documentRepository, runRepository, ExtractionPipeline.DEFAULT_MAX_REPAIR_ATTEMPTS);
    }

    /**
     * 描述：执行一次抽取并持久化文档与运行记录（包括 ERROR 结果）；输入非法或 live 未配置 Key 时抛出异常，不产生记录。
     */
    public RunDetailView extract(String rawFilename, String rawContent, ExtractionMode mode) {
        ExtractionMode actualMode = mode == null ? ExtractionMode.REPLAY : mode;
        String filename = normalizeFilename(rawFilename);
        String content = requireContent(rawContent);

        String runId = UUID.randomUUID().toString();
        String documentId = UUID.randomUUID().toString();
        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();
        log.info("开始抽取：runId={}, mode={}, contentChars={}", runId, actualMode, content.length());

        StructuredExtractor extractor;
        DocumentInput input;
        if (actualMode == ExtractionMode.LIVE) {
            extractor = WebExtractors.live(liveModelProperties.getApiKey(), liveModelProperties.getBaseUrl(),
                    liveModelProperties.getModel());
            input = new DocumentInput(documentId, filename, "text/plain", content);
        } else {
            DatasetDocument sample = dataset.findReplaySample(content)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "回放模式仅支持页面内置样例原文（内容需完全一致）；抽取自定义文本请切换 live 模式"));
            extractor = dataset.replayExtractor(sample);
            input = new DocumentInput(sample.documentId(), filename, "text/plain", content);
        }

        ExtractionSchema schema = dataset.schema();
        List<BusinessRule> rules = dataset.rules();
        ExtractionPipeline pipeline = new ExtractionPipeline(
                extractor,
                new VerificationEngine(rules),
                new TargetedRepairPolicy(rules),
                maxRepairAttempts);
        ExtractionOutcome outcome = pipeline.run(schema, input);

        Instant finishedAt = Instant.now();
        long wallLatencyMs = Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
        long latencyMs = Math.max(wallLatencyMs, outcome.latencyMs());
        if (outcome.status() == ExtractionOutcome.Status.ERROR) {
            log.error("抽取失败：runId={}, mode={}, latencyMs={}, error={}", runId, actualMode, latencyMs,
                    outcome.errorMessage());
        } else {
            log.info("抽取完成：runId={}, mode={}, status={}, repairAttempts={}, latencyMs={}", runId, actualMode,
                    outcome.status(), outcome.repairLog().size(), latencyMs);
        }

        ExtractionRunRecord run = new ExtractionRunRecord(
                runId,
                documentId,
                actualMode.name(),
                schema.schemaId(),
                schema.schemaVersion(),
                outcome.status().name(),
                EvalJson.MAPPER.writeValueAsString(outcome),
                EvalJson.MAPPER.writeValueAsString(outcome.finalReport()),
                EvalJson.MAPPER.writeValueAsString(outcome.repairLog()),
                EvalJson.MAPPER.writeValueAsString(outcome.usage()),
                latencyMs,
                outcome.errorMessage(),
                startedAt,
                finishedAt);
        DocumentRecord document = new DocumentRecord(documentId, filename, "text/plain", content, startedAt);
        documentRepository.save(document);
        runRepository.save(run);
        return toView(run, document);
    }

    /**
     * 描述：分页查询历史记录（page 从 1 开始；size 限制在 1..50）。
     */
    public RunPage listRuns(int page, int size) {
        int actualPage = Math.max(1, page);
        int actualSize = size < 1 ? 10 : Math.min(size, MAX_PAGE_SIZE);
        int offset = (actualPage - 1) * actualSize;
        long total = runRepository.count();
        List<RecentRun> items = offset >= total ? List.of() : runRepository.findRecent(actualSize, offset);
        return new RunPage(items, total, actualPage, actualSize);
    }

    /**
     * 描述：查询单次抽取详情；记录不存在时返回空。
     */
    public Optional<RunDetailView> findDetail(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return runRepository.findById(id).map(run -> {
            DocumentRecord document = documentRepository.findById(run.documentId())
                    .orElse(new DocumentRecord(run.documentId(), "", "text/plain", "", run.createdAt()));
            return toView(run, document);
        });
    }

    private RunDetailView toView(ExtractionRunRecord run, DocumentRecord document) {
        return new RunDetailView(
                run.id(),
                run.documentId(),
                document.filename(),
                document.content(),
                run.mode(),
                run.schemaId(),
                run.schemaVersion(),
                run.status(),
                run.latencyMs(),
                run.errorMessage(),
                run.createdAt(),
                run.finishedAt(),
                readJson(run.outcomeJson()),
                readJson(run.reportJson()),
                readJson(run.repairLogJson()),
                readJson(run.usageJson()));
    }

    private static JsonNode readJson(String json) {
        return EvalJson.MAPPER.readTree(json == null || json.isBlank() ? "null" : json);
    }

    private static String normalizeFilename(String rawFilename) {
        if (rawFilename == null || rawFilename.isBlank()) {
            return "未命名文档.txt";
        }
        String filename = rawFilename.strip();
        if (filename.length() > 255) {
            throw new IllegalArgumentException("文件名长度不能超过 255 个字符");
        }
        if (filename.indexOf('\n') >= 0 || filename.indexOf('\r') >= 0 || filename.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("文件名包含非法控制字符");
        }
        return filename;
    }

    private static String requireContent(String rawContent) {
        if (rawContent == null || rawContent.isBlank()) {
            throw new IllegalArgumentException("文档内容不能为空");
        }
        if (rawContent.length() > MAX_CONTENT_CHARS) {
            throw new IllegalArgumentException("文档内容过长：最多 " + MAX_CONTENT_CHARS + " 个字符");
        }
        return rawContent;
    }
}
