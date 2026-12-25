package io.github.only1nn.fieldloop.eval.report;

import io.github.only1nn.fieldloop.core.model.ExtractionOutcome;

import java.util.List;
import java.util.Objects;

/**
 * 描述：单个文档的评测结果：最终状态、精确匹配、修复轮次、逃逸、标签一致性与最终失配明细。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record DocumentReport(
        String documentId,
        String category,
        ExtractionOutcome.Status status,
        boolean passed,
        boolean exactMatch,
        int repairAttempts,
        boolean blockingEscape,
        boolean initialIssueSetMatches,
        List<String> finalMismatches) {

    public DocumentReport {
        Objects.requireNonNull(documentId, "documentId");
        category = category == null ? "" : category;
        Objects.requireNonNull(status, "status");
        finalMismatches = finalMismatches == null ? List.of() : List.copyOf(finalMismatches);
    }
}
