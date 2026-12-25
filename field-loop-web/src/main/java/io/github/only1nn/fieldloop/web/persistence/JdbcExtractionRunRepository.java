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
 * 描述：基于 Spring JDBC 的抽取运行仓库，只读写本项目 f_extraction_run 表（列表查询关联 f_document 取文件名）。
 *
 * @author n_lhl
 * @since 2026-12-25
 */
public final class JdbcExtractionRunRepository implements ExtractionRunRepository {

    private static final String COLUMNS = "id, document_id, mode, schema_id, schema_version, status, outcome_json, "
            + "report_json, repair_log_json, usage_json, latency_ms, error_message, created_at, finished_at";

    private final JdbcTemplate jdbcTemplate;

    public JdbcExtractionRunRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = Objects.requireNonNull(jdbcTemplate, "jdbcTemplate");
    }

    @Override
    public void save(ExtractionRunRecord run) {
        Objects.requireNonNull(run, "run");
        jdbcTemplate.update("INSERT INTO f_extraction_run (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                run.id(),
                run.documentId(),
                run.mode(),
                run.schemaId(),
                run.schemaVersion(),
                run.status(),
                run.outcomeJson(),
                run.reportJson(),
                run.repairLogJson(),
                run.usageJson(),
                run.latencyMs(),
                run.errorMessage(),
                LocalDateTime.ofInstant(run.createdAt(), ZoneOffset.UTC),
                LocalDateTime.ofInstant(run.finishedAt(), ZoneOffset.UTC));
    }

    @Override
    public Optional<ExtractionRunRecord> findById(String id) {
        if (id == null) {
            return Optional.empty();
        }
        List<ExtractionRunRecord> records = jdbcTemplate.query(
                "SELECT " + COLUMNS + " FROM f_extraction_run WHERE id = ?", ROW_MAPPER, id);
        return records.stream().findFirst();
    }

    @Override
    public List<RecentRun> findRecent(int limit, int offset) {
        if (limit <= 0 || offset < 0) {
            return List.of();
        }
        return jdbcTemplate.query("""
                SELECT r.id, d.filename, r.mode, r.status, r.latency_ms, r.created_at
                FROM f_extraction_run r
                JOIN f_document d ON d.id = r.document_id
                ORDER BY r.created_at DESC, r.id DESC
                LIMIT ? OFFSET ?
                """, (rs, rowNum) -> new RecentRun(
                rs.getString("id"),
                rs.getString("filename"),
                rs.getString("mode"),
                rs.getString("status"),
                rs.getLong("latency_ms"),
                toInstant(rs.getObject("created_at", LocalDateTime.class))), limit, offset);
    }

    @Override
    public long count() {
        Long total = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM f_extraction_run", Long.class);
        return total == null ? 0L : total;
    }

    private static final RowMapper<ExtractionRunRecord> ROW_MAPPER = (rs, rowNum) -> new ExtractionRunRecord(
            rs.getString("id"),
            rs.getString("document_id"),
            rs.getString("mode"),
            rs.getString("schema_id"),
            rs.getString("schema_version"),
            rs.getString("status"),
            rs.getString("outcome_json"),
            rs.getString("report_json"),
            rs.getString("repair_log_json"),
            rs.getString("usage_json"),
            rs.getLong("latency_ms"),
            rs.getString("error_message"),
            toInstant(rs.getObject("created_at", LocalDateTime.class)),
            toInstant(rs.getObject("finished_at", LocalDateTime.class)));

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? Instant.EPOCH : value.toInstant(ZoneOffset.UTC);
    }
}
