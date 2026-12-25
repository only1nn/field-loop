package io.github.only1nn.fieldloop.web.persistence;

import java.time.Instant;
import java.util.Objects;

/**
 * 描述：一次抽取运行的持久化记录，对应 f_extraction_run 表；JSON 列保存完整抽取结果、校验报告、修复审计与用量。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ExtractionRunRecord(
        String id,
        String documentId,
        String mode,
        String schemaId,
        String schemaVersion,
        String status,
        String outcomeJson,
        String reportJson,
        String repairLogJson,
        String usageJson,
        long latencyMs,
        String errorMessage,
        Instant createdAt,
        Instant finishedAt) {

    public ExtractionRunRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(documentId, "documentId");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(schemaId, "schemaId");
        Objects.requireNonNull(schemaVersion, "schemaVersion");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(outcomeJson, "outcomeJson");
        Objects.requireNonNull(reportJson, "reportJson");
        Objects.requireNonNull(repairLogJson, "repairLogJson");
        Objects.requireNonNull(usageJson, "usageJson");
        errorMessage = errorMessage == null ? "" : errorMessage;
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(finishedAt, "finishedAt");
    }
}
