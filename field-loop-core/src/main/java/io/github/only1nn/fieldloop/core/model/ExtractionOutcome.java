package io.github.only1nn.fieldloop.core.model;

import java.util.List;
import java.util.Objects;

/**
 * 描述：抽取闭环最终结果：状态、首轮/最终输出与报告、修复审计、累计用量与耗时。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ExtractionOutcome(
        Status status,
        ExtractionOutput initialOutput,
        ExtractionOutput output,
        VerificationReport initialReport,
        VerificationReport finalReport,
        List<RepairAttempt> repairLog,
        Usage usage,
        long latencyMs,
        String errorMessage) {

    /**
     * 描述：最终状态：通过 / 修复通过 / 需人工复核 / 错误。
     *
     * @author n_lhl
     * @since 2026-12-25
     */
    public enum Status {
        PASS,
        REPAIRED,
        NEEDS_REVIEW,
        ERROR
    }

    public ExtractionOutcome {
        Objects.requireNonNull(status, "status");
        initialReport = initialReport == null ? VerificationReport.empty() : initialReport;
        finalReport = finalReport == null ? VerificationReport.empty() : finalReport;
        repairLog = repairLog == null ? List.of() : List.copyOf(repairLog);
        usage = usage == null ? Usage.ZERO : usage;
        latencyMs = Math.max(0, latencyMs);
        errorMessage = errorMessage == null ? "" : errorMessage;
    }

    public boolean passed() {
        return status == Status.PASS || status == Status.REPAIRED;
    }
}
