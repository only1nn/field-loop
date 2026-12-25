package io.github.only1nn.fieldloop.core.model;

import java.util.Objects;

/**
 * 描述：待抽取的纯文本文档输入。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record DocumentInput(String documentId, String sourceName, String mediaType, String text) {

    public DocumentInput {
        Objects.requireNonNull(documentId, "documentId");
        Objects.requireNonNull(sourceName, "sourceName");
        Objects.requireNonNull(text, "text");
        mediaType = (mediaType == null || mediaType.isBlank()) ? "text/plain" : mediaType;
        if (!mediaType.toLowerCase().startsWith("text/")) {
            throw new IllegalArgumentException("v0.1 只接受纯文本输入，mediaType=" + mediaType);
        }
    }
}
