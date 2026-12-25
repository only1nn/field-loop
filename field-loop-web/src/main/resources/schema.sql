CREATE TABLE IF NOT EXISTS f_document (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    content MEDIUMTEXT NOT NULL,
    created_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS f_extraction_run (
    id VARCHAR(36) NOT NULL PRIMARY KEY,
    document_id VARCHAR(36) NOT NULL,
    mode VARCHAR(16) NOT NULL,
    schema_id VARCHAR(100) NOT NULL,
    schema_version VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    outcome_json MEDIUMTEXT NOT NULL,
    report_json MEDIUMTEXT NOT NULL,
    repair_log_json MEDIUMTEXT NOT NULL,
    usage_json MEDIUMTEXT NOT NULL,
    latency_ms BIGINT NOT NULL,
    error_message TEXT NULL,
    created_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_f_extraction_run_document FOREIGN KEY (document_id) REFERENCES f_document(id),
    INDEX idx_f_extraction_run_created_at (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
