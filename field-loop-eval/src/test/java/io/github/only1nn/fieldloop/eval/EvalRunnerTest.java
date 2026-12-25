package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.core.model.ExtractionOutcome;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.eval.gate.GateCheck;
import io.github.only1nn.fieldloop.eval.gate.GateConfig;
import io.github.only1nn.fieldloop.eval.model.EvaluationDataset;
import io.github.only1nn.fieldloop.eval.report.ReportFiles;
import io.github.only1nn.fieldloop.eval.report.ReportWriter;
import io.github.only1nn.fieldloop.eval.report.EvalReport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * 描述：EvalRunner 端到端离线评测与报告落盘测试。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
class EvalRunnerTest {

    @TempDir
    Path tmp;

    @Test
    void repairedDatasetReachesPerfectFinalMetricsAndPassesDefaultGate() throws IOException {
        ExtractionSchema schema = EvalFixtures.schema();
        Path root = EvalFixtures.writeDataset(tmp.resolve("ds"), EvalFixtures.repairedB());
        EvaluationDataset dataset = new DatasetLoader().load(new PathResourceSource(root), schema);
        EvalReport report = new EvalRunner().run(dataset, schema,
                List.of(new EvalFixtures.InvoiceTotalRule(true)),
                new ReplayExtractor(schema, dataset), 2, GateConfig.defaults());

        EvalReport.Metrics metrics = report.metrics();
        assertThat(report.datasetId()).isEqualTo("demo-invoice-v1");
        assertThat(report.schemaId()).isEqualTo("demo.invoice");
        assertThat(report.schemaVersion()).isEqualTo("v1");
        assertThat(report.extractor()).isEqualTo("replay");
        assertThat(report.model()).isEqualTo("replay-fixture");

        assertThat(metrics.initialMicro().tp()).isEqualTo(11);
        assertThat(metrics.initialMicro().fp()).isEqualTo(1);
        assertThat(metrics.initialMicro().fn()).isEqualTo(1);
        assertThat(metrics.initialMicro().f1()).isCloseTo(11.0 / 12.0, within(1e-9));
        assertThat(metrics.initialMacroF1()).isCloseTo(0.875, within(1e-9));

        assertThat(metrics.finalMicro().precision()).isCloseTo(1.0, within(1e-9));
        assertThat(metrics.finalMicro().recall()).isCloseTo(1.0, within(1e-9));
        assertThat(metrics.finalMicro().f1()).isCloseTo(1.0, within(1e-9));
        assertThat(metrics.finalMacroF1()).isCloseTo(1.0, within(1e-9));
        assertThat(metrics.exactMatchRate()).isCloseTo(1.0, within(1e-9));
        assertThat(metrics.passRate()).isCloseTo(1.0, within(1e-9));
        assertThat(metrics.repairEntered()).isEqualTo(1);
        assertThat(metrics.repairSucceeded()).isEqualTo(1);
        assertThat(metrics.repairSuccessRate()).isCloseTo(1.0, within(1e-9));
        assertThat(metrics.blockingEscaped()).isZero();
        assertThat(metrics.blockingEscapeRate()).isZero();
        assertThat(metrics.averageRepairAttempts()).isCloseTo(1.0, within(1e-9));
        assertThat(metrics.maxRepairAttemptsUsed()).isEqualTo(1);
        assertThat(metrics.totalInputTokens()).isZero();
        assertThat(metrics.totalOutputTokens()).isZero();
        assertThat(metrics.totalTokens()).isZero();
        assertThat(metrics.totalLatencyMs()).isZero();
        assertThat(metrics.averageLatencyMs()).isZero();
        assertThat(metrics.issueLabelMismatches()).isZero();

        assertThat(report.documents()).hasSize(2);
        assertThat(report.documents().get(0).documentId()).isEqualTo("doc-a");
        assertThat(report.documents().get(0).status()).isEqualTo(ExtractionOutcome.Status.PASS);
        assertThat(report.documents().get(0).exactMatch()).isTrue();
        assertThat(report.documents().get(0).repairAttempts()).isZero();
        assertThat(report.documents().get(1).documentId()).isEqualTo("doc-b");
        assertThat(report.documents().get(1).status()).isEqualTo(ExtractionOutcome.Status.REPAIRED);
        assertThat(report.documents().get(1).category()).isEqualTo("repair");
        assertThat(report.documents().get(1).exactMatch()).isTrue();
        assertThat(report.documents().get(1).repairAttempts()).isEqualTo(1);
        assertThat(report.documents().get(1).initialIssueSetMatches()).isTrue();
        assertThat(report.documents().get(1).blockingEscape()).isFalse();

        assertThat(report.fieldMetricsInitial()).extracting("field")
                .containsExactly("name", "amount", "items[].label", "items[].value");
        assertThat(report.fieldMetricsFinal()).hasSize(4);
        assertThat(report.fieldMetricsFinal()).allSatisfy(metric -> assertThat(metric.f1()).isCloseTo(1.0, within(1e-9)));
        assertThat(report.gate().passed()).isTrue();
        assertThat(report.gate().checks()).allSatisfy(check -> assertThat(check.passed()).isTrue());
        assertThat(report.gate().checks()).extracting(GateCheck::id)
                .contains("blockingEscape", "repairAttemptBound", "issueLabelMismatch",
                        "finalMicroF1", "finalMacroF1", "exactMatchRate", "repairSuccessRate",
                        "baselineMicroF1", "baselineExactMatch");
    }

    @Test
    void unrepairedBlockingIssueFailsGateAndIsReported() throws IOException {
        ExtractionSchema schema = EvalFixtures.schema();
        Path root = EvalFixtures.writeDataset(tmp.resolve("ds-unrepaired"), "[]");
        EvaluationDataset dataset = new DatasetLoader().load(new PathResourceSource(root), schema);
        EvalReport report = new EvalRunner().run(dataset, schema,
                List.of(new EvalFixtures.InvoiceTotalRule(false)),
                new ReplayExtractor(schema, dataset), 2, GateConfig.defaults());

        EvalReport.Metrics metrics = report.metrics();
        assertThat(metrics.finalMicro().f1()).isCloseTo(11.0 / 12.0, within(1e-9));
        assertThat(metrics.finalMacroF1()).isCloseTo(0.875, within(1e-9));
        assertThat(metrics.exactMatchRate()).isCloseTo(0.5, within(1e-9));
        assertThat(metrics.passRate()).isCloseTo(0.5, within(1e-9));
        assertThat(metrics.repairEntered()).isEqualTo(1);
        assertThat(metrics.repairSucceeded()).isZero();
        assertThat(metrics.repairSuccessRate()).isZero();
        assertThat(metrics.averageRepairAttempts()).isZero();
        assertThat(metrics.maxRepairAttemptsUsed()).isZero();
        assertThat(metrics.blockingEscaped()).isZero();
        assertThat(metrics.issueLabelMismatches()).isZero();

        assertThat(report.documents().get(1).status()).isEqualTo(ExtractionOutcome.Status.NEEDS_REVIEW);
        assertThat(report.documents().get(1).passed()).isFalse();
        assertThat(report.documents().get(1).exactMatch()).isFalse();
        assertThat(report.documents().get(1).blockingEscape()).isFalse();
        assertThat(report.documents().get(1).finalMismatches()).anyMatch(text -> text.contains("amount"));

        assertThat(report.gate().passed()).isFalse();
        assertThat(report.gate().checks().stream().filter(check -> !check.passed()).map(GateCheck::id))
                .contains("finalMicroF1", "finalMacroF1", "exactMatchRate", "repairSuccessRate",
                        "baselineMicroF1", "baselineExactMatch")
                .doesNotContain("blockingEscape", "repairAttemptBound", "issueLabelMismatch");
    }

    @Test
    void reportWriterProducesJsonAndReadableMarkdown() throws IOException {
        ExtractionSchema schema = EvalFixtures.schema();
        Path root = EvalFixtures.writeDataset(tmp.resolve("ds-report"), EvalFixtures.repairedB());
        EvaluationDataset dataset = new DatasetLoader().load(new PathResourceSource(root), schema);
        EvalReport report = new EvalRunner().run(dataset, schema,
                List.of(new EvalFixtures.InvoiceTotalRule(true)),
                new ReplayExtractor(schema, dataset), 2, GateConfig.defaults());

        ReportFiles files = new ReportWriter().write(report, tmp.resolve("out/reports/eval-report.json"));
        assertThat(files.json()).exists();
        assertThat(files.markdown()).exists();
        assertThat(files.json().getFileName().toString()).isEqualTo("eval-report.json");
        assertThat(files.markdown().getFileName().toString()).isEqualTo("eval-report.md");
        String json = Files.readString(files.json(), StandardCharsets.UTF_8);
        assertThat(json).contains("\"datasetId\"", "demo-invoice-v1", "\"documents\"", "\"gate\"");
        String markdown = Files.readString(files.markdown(), StandardCharsets.UTF_8);
        assertThat(markdown).contains("# field-loop 评测报告", "**PASS**", "demo-invoice-v1",
                "## 汇总指标", "## 门禁检查", "## 最终逐字段指标", "## 样本明细",
                "doc-b", "REPAIRED", "全部样本精确匹配且通过。");
    }
}
