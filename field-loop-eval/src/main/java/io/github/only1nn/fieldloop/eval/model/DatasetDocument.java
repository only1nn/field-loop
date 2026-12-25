package io.github.only1nn.fieldloop.eval.model;

import java.util.Objects;

/**
 * 描述：评测数据集中的单个文档：标识、原文来源、纯文本、gold 与回放脚本。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record DatasetDocument(
        String documentId,
        String sourceName,
        String text,
        GoldRecord gold,
        ReplayScript script) {

    public DatasetDocument {
        Objects.requireNonNull(documentId, "documentId");
        Objects.requireNonNull(sourceName, "sourceName");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(gold, "gold");
        Objects.requireNonNull(script, "script");
    }
}
