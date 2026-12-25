package io.github.only1nn.fieldloop.eval.report;

import io.github.only1nn.fieldloop.eval.gate.GateResult;
import io.github.only1nn.fieldloop.eval.metrics.AggregateMetrics;

import java.util.List;
import java.util.Objects;

/**
 * 描述：一次离线评测的完整报告：元信息、指标、逐字段指标、逐文档明细与门禁结果。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record EvalReport(
        String datasetId,
        String schemaId,
        String schemaVersion,
        String extractor,
        String model,
        Metrics metrics,
        List<FieldMetric> fieldMetricsInitial,
        List<FieldMetric> fieldMetricsFinal,
        List<DocumentReport> documents,
        GateResult gate) {

    /**
     * 描述：汇总指标：首轮/最终字段级微平均、宏平均、整单精确率、通过率、修复成功率与轮次、逃逸、标签失配、token 与耗时。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public record Metrics(
            AggregateMetrics initialMicro,
            AggregateMetrics finalMicro,
            double initialMacroF1,
            double finalMacroF1,
            double exactMatchRate,
            double passRate,
            double repairSuccessRate,
            int repairEntered,
            int repairSucceeded,
            double blockingEscapeRate,
            int blockingEscaped,
            double averageRepairAttempts,
            int maxRepairAttemptsUsed,
            long totalInputTokens,
            long totalOutputTokens,
            long totalTokens,
            long totalLatencyMs,
            double averageLatencyMs,
            int issueLabelMismatches) {
    }

    public EvalReport {
        Objects.requireNonNull(datasetId, "datasetId");
        Objects.requireNonNull(schemaId, "schemaId");
        Objects.requireNonNull(schemaVersion, "schemaVersion");
        extractor = extractor == null ? "" : extractor;
        model = model == null ? "" : model;
        Objects.requireNonNull(metrics, "metrics");
        fieldMetricsInitial = fieldMetricsInitial == null ? List.of() : List.copyOf(fieldMetricsInitial);
        fieldMetricsFinal = fieldMetricsFinal == null ? List.of() : List.copyOf(fieldMetricsFinal);
        documents = documents == null ? List.of() : List.copyOf(documents);
        Objects.requireNonNull(gate, "gate");
    }
}
