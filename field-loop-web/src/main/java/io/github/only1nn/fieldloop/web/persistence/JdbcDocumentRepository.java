package io.github.only1nn.fieldloop.web.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 描述：基于 Spring JDBC 的文档仓库，只读写本项目 f_document 表。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class JdbcDocumentRepository implements DocumentRepository {

    private final JdbcTemplate jdbcTemplate;

    public JdbcDocumentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate");
    }

    @Override
    public void save(DocumentRecord document) {
        Objects.requireNonNull(document, "document");
        jdbcTemplate.update("INSERT INTO f_document (id, filename, content_type, content, created_at) VALUES (?, ?, ?, ?, ?)",
                document.id(),
                document.filename(),
                document.contentType(),
                document.content(),
                LocalDateTime.ofInstant(document.createdAt(), ZoneOffset.UTC));
    }

    @Override
    public Optional<DocumentRecord> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        List<DocumentRecord> records = jdbcTemplate.query(
                "SELECT id, filename, content_type, content, created_at FROM f_document WHERE id = ?",
                ROW_MAPPER,
                id);
        return records.stream().findFirst();
    }

    private static final RowMapper<DocumentRecord> ROW_MAPPER = (rs, rowNum) -> {
        LocalDateTime createdAt = rs.getObject("created_at", LocalDateTime.class);
        return new DocumentRecord(
                rs.getString("id"),
                rs.getString("filename"),
                rs.getString("content_type"),
                rs.getString("content"),
                createdAt == null ? Instant.EPOCH : createdAt.toInstant(ZoneOffset.UTC));
    };
}
