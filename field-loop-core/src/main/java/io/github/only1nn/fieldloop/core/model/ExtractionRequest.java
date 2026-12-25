package io.github.only1nn.fieldloop.core.model;

import java.util.Objects;

/**
 * 描述：首轮抽取请求：Schema 与文本文档。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record ExtractionRequest(ExtractionSchema schema, DocumentInput document) {

    public ExtractionRequest {
        Objects.requireNonNull(schema, "schema");
        Objects.requireNonNull(document, "document");
    }
}
