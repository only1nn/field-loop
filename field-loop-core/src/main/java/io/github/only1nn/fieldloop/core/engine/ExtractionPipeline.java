package io.github.only1nn.fieldloop.core.engine;

import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractedField;
import io.github.only1nn.fieldloop.core.model.ExtractionOutcome;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionRequest;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.Issue;
import io.github.only1nn.fieldloop.core.model.RepairAttempt;
import io.github.only1nn.fieldloop.core.model.RepairRequest;
import io.github.only1nn.fieldloop.core.model.Usage;
import io.github.only1nn.fieldloop.core.model.VerificationReport;
import io.github.only1nn.fieldloop.core.spi.Repairer;
import io.github.only1nn.fieldloop.core.spi.RepairPlanContext;
import io.github.only1nn.fieldloop.core.spi.StructuredExtractor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 描述：抽取闭环编排：首轮抽取 → 规范化 → 校验 → 定向修复（有上限、只在指定目标合并、无进展即停）→ 重校验 → 结果状态与审计。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class ExtractionPipeline {

    public static final int DEFAULT_MAX_REPAIR_ATTEMPTS = 2;
    private static final System.Logger LOGGER = System.getLogger(ExtractionPipeline.class.getName());

    private final StructuredExtractor extractor;
    private final VerificationEngine verifier;
    private final OutputNormalizer normalizer;
    private final Repairer repairer;
    private final int maxRepairAttempts;

    public ExtractionPipeline(StructuredExtractor extractor, VerificationEngine verifier, Repairer repairer) {
        this(extractor, verifier, repairer, DEFAULT_MAX_REPAIR_ATTEMPTS);
    }

    public ExtractionPipeline(StructuredExtractor extractor, VerificationEngine verifier, Repairer repairer, int maxRepairAttempts) {
        this.extractor = Objects.requireNonNull(extractor, "extractor");
        this.verifier = Objects.requireNonNull(verifier, "verifier");
        this.repairer = Objects.requireNonNull(repairer, "repairer");
        if (maxRepairAttempts < 0) {
            throw new IllegalArgumentException("maxRepairAttempts 不能为负数");
        }
        this.normalizer = new OutputNormalizer();
        this.maxRepairAttempts = maxRepairAttempts;
    }

    public int maxRepairAttempts() {
        return maxRepairAttempts;
    }

    /**
     * 描述：执行完整抽取闭环；可预期与不可预期运行异常都转为 ERROR 结果，不向外抛出，错误消息做最小脱敏。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public ExtractionOutcome run(ExtractionSchema schema, DocumentInput document) {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(document, "document");
        long startedNanos = System.nanoTime();
        Usage totalUsage = Usage.ZERO;
        long totalLatency = 0L;
        List<RepairAttempt> repairLog = new ArrayList<>();
        ExtractionOutput initialOutput = null;
        ExtractionOutput currentOutput = null;
        VerificationReport initialReport = VerificationReport.empty();
        VerificationReport currentReport = VerificationReport.empty();
        try {
            ExtractionOutput rawInitial = requireOutput(extractor.extract(new ExtractionRequest(schema, document)));
            initialOutput = normalizer.normalize(schema, rawInitial);
            totalUsage = initialOutput.usage();
            totalLatency = initialOutput.latencyMs();
            initialReport = verifier.verify(schema, document, initialOutput);
            currentReport = initialReport;
            currentOutput = initialOutput;

            int attempts = 0;
            while (currentReport.hasBlocking() && attempts < maxRepairAttempts) {
                RepairPlanContext planContext = new RepairPlanContext(
                        schema, document, currentOutput, currentReport, attempts, maxRepairAttempts);
                Optional<RepairRequest> planOption = repairer.plan(planContext);
                if (planOption == null || planOption.isEmpty()) {
                    break;
                }
                RepairRequest plan = planOption.get();
                String signatureBefore = currentReport.blockingSignature();
                Map<String, Object> beforeValues = valuesOf(currentOutput, plan.targetPaths());

                ExtractionOutput rawRepair = requireOutput(extractor.repair(plan));
                ExtractionOutput normalizedRepair = normalizer.normalize(schema, rawRepair);
                totalUsage = totalUsage.plus(normalizedRepair.usage());
                totalLatency += normalizedRepair.latencyMs();
                List<ExtractedField> mergedFields = mergeTargets(currentOutput, normalizedRepair, plan.targetPaths());
                ExtractionOutput merged = new ExtractionOutput(
                        currentOutput.schemaId(),
                        currentOutput.schemaVersion(),
                        mergedFields,
                        totalUsage,
                        totalLatency,
                        normalizeMeta(normalizedRepair.extractor(), currentOutput.extractor()),
                        normalizeMeta(normalizedRepair.model(), currentOutput.model()));
                VerificationReport newReport = verifier.verify(schema, document, merged);

                Set<String> newBlockingSignatures = newReport.blockingSignatures();
                List<Issue> resolved = currentReport.blocking().stream()
                        .filter(issue -> !newBlockingSignatures.contains(issue.signature()))
                        .toList();
                boolean progressed = !newReport.blockingSignature().equals(signatureBefore);
                repairLog.add(new RepairAttempt(
                        attempts + 1,
                        currentReport.blocking(),
                        plan.targetPaths(),
                        beforeValues,
                        valuesOf(merged, plan.targetPaths()),
                        resolved,
                        newReport.blocking(),
                        normalizedRepair.usage(),
                        normalizedRepair.latencyMs(),
                        progressed));
                attempts++;
                currentOutput = merged;
                currentReport = newReport;
                if (newReport.hasBlocking() && !progressed) {
                    break;
                }
            }

            if (!currentReport.hasBlocking()) {
                ExtractionOutcome.Status status = repairLog.isEmpty()
                        ? ExtractionOutcome.Status.PASS
                        : ExtractionOutcome.Status.REPAIRED;
                return new ExtractionOutcome(status, initialOutput, currentOutput, initialReport, currentReport,
                        repairLog, totalUsage, totalLatency, "");
            }
            return new ExtractionOutcome(ExtractionOutcome.Status.NEEDS_REVIEW, initialOutput, currentOutput,
                    initialReport, currentReport, repairLog, totalUsage, totalLatency, "");
        } catch (RuntimeException ex) {
            long wallLatency = Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
            String safeMessage = sanitize(ex);
            RuntimeException safeException = new RuntimeException(safeMessage);
            safeException.setStackTrace(ex.getStackTrace());
            LOGGER.log(System.Logger.Level.ERROR,
                    "抽取流水线执行失败 documentId=" + document.documentId() + " schemaId=" + schema.schemaId(),
                    safeException);
            return new ExtractionOutcome(ExtractionOutcome.Status.ERROR, initialOutput, currentOutput,
                    initialReport, currentReport, repairLog, totalUsage, Math.max(totalLatency, wallLatency), safeMessage);
        }
    }

    private ExtractionOutput requireOutput(ExtractionOutput output) {
        if (output == null) {
            throw new IllegalStateException("抽取器返回了 null");
        }
        return output;
    }

    private Map<String, Object> valuesOf(ExtractionOutput output, List<String> paths) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (String path : paths) {
            values.put(path, output.findField(path).map(ExtractedField::value).orElse(null));
        }
        return values;
    }

    private List<ExtractedField> mergeTargets(ExtractionOutput current, ExtractionOutput repair, List<String> targets) {
        Map<String, ExtractedField> merged = new LinkedHashMap<>();
        for (ExtractedField field : current.fields()) {
            merged.put(field.path(), field);
        }
        for (String target : targets) {
            Optional<ExtractedField> repaired = repair.findField(target);
            if (repaired.isPresent()) {
                ExtractedField field = repaired.get();
                merged.put(target, new ExtractedField(target, field.value(), field.rawValue(), field.provenance(), field.confidence()));
            }
        }
        return new ArrayList<>(merged.values());
    }

    private String normalizeMeta(String preferred, String fallback) {
        if (preferred != null && !preferred.isBlank()) {
            return preferred;
        }
        return fallback == null ? "" : fallback;
    }

    private String sanitize(RuntimeException ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String detail = ex.getMessage() != null ? ex.getMessage() : root.getMessage();
        String message = ex.getClass().getSimpleName() + ": " + (detail == null ? "未知错误" : detail);
        if (root != ex) {
            String rootMessage = root.getMessage();
            message += " (cause: " + root.getClass().getSimpleName() + ": "
                    + (rootMessage == null || rootMessage.isBlank() ? "无消息" : rootMessage) + ")";
        }
        message = message
                .replaceAll("sk-[A-Za-z0-9_\\-]{6,}", "sk-***")
                .replaceAll("(?i)bearer\\s+[A-Za-z0-9._\\-]+", "Bearer ***");
        return message.length() > 800 ? message.substring(0, 800) : message;
    }
}
