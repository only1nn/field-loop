package io.github.only1nn.fieldloop.core.spi;

import io.github.only1nn.fieldloop.core.model.DocumentInput;
import io.github.only1nn.fieldloop.core.model.ExtractionOutput;
import io.github.only1nn.fieldloop.core.model.ExtractionSchema;
import io.github.only1nn.fieldloop.core.model.VerificationReport;

import java.util.Objects;

/**
 * 描述：判断是否修复以及如何定向修复所需的上下文。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record RepairPlanContext(
        ExtractionSchema schema,
        DocumentInput document,
        ExtractionOutput currentOutput,
        VerificationReport report,
        int attemptsUsed,
        int maxAttempts) {

    public RepairPlanContext {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(document, "document");
        Objects.requireNonNull(currentOutput, "currentOutput");
        Objects.requireNonNull(report, "report");
        if (attemptsUsed < 0 || maxAttempts < 0) {
            throw new IllegalArgumentException("attemptsUsed/maxAttempts 不能为负数");
        }
    }
}
