package io.github.only1nn.fieldloop.web.extraction;

import tools.jackson.databind.JsonNode;

import java.time.Instant;

/**
 * 描述：单次抽取的只读详情视图：文档原文、最终状态、完整 outcome、校验报告、修复审计与 usage。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record RunDetailView(
        String id,
        String documentId,
        String filename,
        String content,
        String mode,
        String schemaId,
        String schemaVersion,
        String status,
        long latencyMs,
        String errorMessage,
        Instant createdAt,
        Instant finishedAt,
        JsonNode outcome,
        JsonNode report,
        JsonNode repairLog,
        JsonNode usage) {
}
