package io.github.only1nn.fieldloop.eval;

import io.github.only1nn.fieldloop.core.engine.ExtractionPipeline;
import io.github.only1nn.fieldloop.core.engine.TargetedRepairPolicy;
import io.github.only1nn.fieldloop.core.engine.VerificationEngine;
import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractionOutcome;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.FieldDefinition;
import io.github.only1nn.fieldloop.core.model.FieldType;
import io.github.only1nn.fieldloop.core.model.Usage;
import io.github.only1nn.fieldloop.core.spi.BusinessRule;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;
import io.github.only1nn.fieldloop.eval.gate.GateConfig;
import io.github.only1nn.fieldloop.eval.gate.GateEvaluator;
import io.github.only1nn.fieldloop.eval.gate.GateResult;
import io.github.only1nn.fieldloop.eval.metrics.AggregateMetrics;
import io.github.only1nn.fieldloop.eval.metrics.FieldComparator;
import io.github.only1nn.fieldloop.eval.metrics.FieldComparison;
import io.github.only1nn.fieldloop.eval.metrics.FieldCounts;
import io.github.only1nn.fieldloop.eval.model.DatasetDocument;
import io.github.only1nn.fieldloop.eval.model.EvaluationDataset;
import io.github.only1nn.fieldloop.eval.model.ExpectedIssue;
import io.github.only1nn.fieldloop.eval.report.DocumentReport;
import io.github.only1nn.fieldloop.eval.report.EvalReport;
import io.github.only1nn.fieldloop.eval.report.FieldMetric;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 描述：离线评测编排：对数据集逐文档跑完整抽取闭环，计算首轮/最终字段级 P/R/F1、整单精确率、修复成功率、逃逸、标签一致与门禁结果。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class EvalRunner {

    private final FieldComparator comparator = new FieldComparator();
    private final GateEvaluator gateEvaluator = new GateEvaluator();

    /**
     * 描述：执行离线评测；不访问网络、不写数据库，所有输入与输出均为内存对象。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public EvalReport run(EvaluationDataset dataset, ExtractionSchema schema, List<BusinessRule> rules,
                          StructuredExtractor extractor, int maxRepairAttempts, GateConfig gate) {
        Objects.requireNonNull(dataset, "dataset");
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(extractor, "extractor");
        Objects.requireNonNull(gate, "gate");
        if (dataset.documents().isEmpty()) {
            throw new IllegalArgumentException("评测数据集不能为空");
        }
        if (!dataset.manifest().schemaId().equals(schema.schemaId())
                || !dataset.manifest().schemaVersion().equals(schema.schemaVersion())) {
            throw new IllegalArgumentException("数据集与 Schema 版本不一致");
        }

        VerificationEngine verifier = new VerificationEngine(rules);
        TargetedRepairPolicy policy = new TargetedRepairPolicy(rules);
        ExtractionPipeline pipeline = new ExtractionPipeline(extractor, verifier, policy, maxRepairAttempts);

        Map<String, FieldCounts> initialTotals = zeroTotals(schema);
        Map<String, FieldCounts> finalTotals = zeroTotals(schema);
        List<DocumentReport> documents = new ArrayList<>();
        Set<String> extractorNames = new LinkedHashSet<>();
        Set<String> modelNames = new LinkedHashSet<>();

        int passedCount = 0;
        int exactCount = 0;
        int repairEntered = 0;
        int repairSucceeded = 0;
        int blockingEscaped = 0;
        int issueLabelMismatches = 0;
        long totalRepairAttempts = 0L;
        int maxRepairAttemptsUsed = 0;
        long totalInputTokens = 0L;
        long totalOutputTokens = 0L;
        long totalTokens = 0L;
        long totalLatencyMs = 0L;

        for (DatasetDocument document : dataset.documents()) {
            DocumentInput input = new DocumentInput(document.documentId(), document.sourceName(), "text/plain", document.text());
            ExtractionOutcome outcome = pipeline.run(schema, input);
            Map<String, Object> goldFields = document.gold().fields();
            Map<String, Object> initialActual = outcome.initialOutput() == null ? Map.of() : outcome.initialOutput().valueMap();
            Map<String, Object> finalActual = outcome.output() == null ? Map.of() : outcome.output().valueMap();
            FieldComparison initialComparison = comparator.compare(schema, goldFields, initialActual);
            FieldComparison finalComparison = comparator.compare(schema, goldFields, finalActual);
            merge(initialTotals, initialComparison.counts());
            merge(finalTotals, finalComparison.counts());

            boolean passed = outcome.passed();
            if (passed) {
                passedCount++;
            }
            boolean exact = finalComparison.exactMatch();
            if (exact) {
                exactCount++;
            }
            boolean entered = outcome.initialReport().hasBlocking();
            boolean succeeded = entered && outcome.status() == ExtractionOutcome.Status.REPAIRED;
            if (entered) {
                repairEntered++;
            }
            if (succeeded) {
                repairSucceeded++;
            }
            int attempts = outcome.repairLog().size();
            totalRepairAttempts += attempts;
            maxRepairAttemptsUsed = Math.max(maxRepairAttemptsUsed, attempts);

            boolean escaped = passed && (outcome.output() == null
                    || verifier.verify(schema, input, outcome.output()).hasBlocking());
            if (escaped) {
                blockingEscaped++;
            }

            Set<String> expectedSignatures = new HashSet<>();
            for (ExpectedIssue expectedIssue : document.gold().expectedInitialBlockingIssues()) {
                expectedSignatures.add(expectedIssue.signature());
            }
            boolean issueSetMatches = expectedSignatures.equals(new HashSet<>(outcome.initialReport().blockingSignatures()));
            if (!issueSetMatches) {
                issueLabelMismatches++;
            }

            ExtractionOutput shown = outcome.output() != null ? outcome.output() : outcome.initialOutput();
            if (shown != null) {
                if (shown.extractor() != null && !shown.extractor().isBlank()) {
                    extractorNames.add(shown.extractor());
                }
                if (shown.model() != null && !shown.model().isBlank()) {
                    modelNames.add(shown.model());
                }
            }
            Usage usage = outcome.usage();
            totalInputTokens += usage.inputTokens();
            totalOutputTokens += usage.outputTokens();
            totalTokens += usage.totalTokens();
            totalLatencyMs += outcome.latencyMs();

            documents.add(new DocumentReport(
                    document.documentId(),
                    document.gold().category(),
                    outcome.status(),
                    passed,
                    exact,
                    attempts,
                    escaped,
                    issueSetMatches,
                    finalComparison.mismatches()));
        }

        int total = documents.size();
        EvalReport.Metrics metrics = new EvalReport.Metrics(
                AggregateMetrics.from(initialTotals.values()),
                AggregateMetrics.from(finalTotals.values()),
                macroF1(initialTotals.values()),
                macroF1(finalTotals.values()),
                (double) exactCount / total,
                (double) passedCount / total,
                repairEntered == 0 ? 1.0 : (double) repairSucceeded / repairEntered,
                repairEntered,
                repairSucceeded,
                (double) blockingEscaped / total,
                blockingEscaped,
                repairEntered == 0 ? 0.0 : (double) totalRepairAttempts / repairEntered,
                maxRepairAttemptsUsed,
                totalInputTokens,
                totalOutputTokens,
                totalTokens,
                totalLatencyMs,
                (double) totalLatencyMs / total,
                issueLabelMismatches);
        GateResult gateResult = gateEvaluator.evaluate(metrics, maxRepairAttempts, gate);
        return new EvalReport(
                dataset.manifest().datasetId(),
                schema.schemaId(),
                schema.schemaVersion(),
                String.join(",", extractorNames),
                String.join(",", modelNames),
                metrics,
                fieldMetrics(initialTotals),
                fieldMetrics(finalTotals),
                documents,
                gateResult);
    }

    private Map<String, FieldCounts> zeroTotals(ExtractionSchema schema) {
        Map<String, FieldCounts> totals = new LinkedHashMap<>();
        for (FieldDefinition field : schema.fields()) {
            if (field.type() == FieldType.LIST && !field.itemFields().isEmpty()) {
                for (FieldDefinition item : field.itemFields()) {
                    String slot = field.path() + "[]." + item.path();
                    totals.put(slot, new FieldCounts(slot, 0, 0, 0));
                }
            } else {
                totals.put(field.path(), new FieldCounts(field.path(), 0, 0, 0));
            }
        }
        return totals;
    }

    private void merge(Map<String, FieldCounts> totals, Map<String, FieldCounts> partial) {
        for (Map.Entry<String, FieldCounts> entry : partial.entrySet()) {
            FieldCounts add = entry.getValue();
            FieldCounts current = totals.getOrDefault(entry.getKey(), new FieldCounts(entry.getKey(), 0, 0, 0));
            totals.put(entry.getKey(), current.plus(add.tp(), add.fp(), add.fn()));
        }
    }

    private List<FieldMetric> fieldMetrics(Map<String, FieldCounts> totals) {
        List<FieldMetric> metrics = new ArrayList<>();
        for (FieldCounts counts : totals.values()) {
            metrics.add(FieldMetric.from(counts));
        }
        return metrics;
    }

    private double macroF1(Collection<FieldCounts> counts) {
        if (counts.isEmpty()) {
            return 1.0;
        }
        double sum = 0.0;
        for (FieldCounts count : counts) {
            sum += count.f1();
        }
        return sum / counts.size();
    }
}
