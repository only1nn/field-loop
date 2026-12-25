package io.github.only1nn.fieldloop.web.persistence;

import java.time.Instant;
import java.util.Objects;

/**
 * 描述：待抽取文档的持久化记录，对应 f_document 表。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public record DocumentRecord(String id, String filename, String contentType, String content, Instant createdAt) {

    public DocumentRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(filename, "filename");
        Objects.requireNonNull(contentType, "contentType");
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(createdAt, "createdAt");
    }
}
