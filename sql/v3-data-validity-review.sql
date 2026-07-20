USE yunwei_platform_v3;

ALTER TABLE device_data_rtd
    ADD COLUMN review_status VARCHAR(20) NOT NULL DEFAULT 'unreviewed' AFTER calculation_basis,
    ADD COLUMN reviewed_value DOUBLE AFTER review_status,
    ADD COLUMN review_reason_code VARCHAR(40) AFTER reviewed_value,
    ADD COLUMN review_reason VARCHAR(500) AFTER review_reason_code,
    ADD COLUMN review_qc_record_id BIGINT AFTER review_reason,
    ADD COLUMN reviewed_by BIGINT AFTER review_qc_record_id,
    ADD COLUMN reviewed_at DATETIME AFTER reviewed_by;

CREATE TABLE IF NOT EXISTS data_validity_review (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    rtd_id BIGINT NOT NULL,
    data_id BIGINT,
    device_id BIGINT NOT NULL,
    factor_code VARCHAR(50) NOT NULL,
    data_type VARCHAR(20),
    stat_type VARCHAR(20),
    data_time DATETIME NOT NULL,
    original_value DOUBLE,
    original_flag VARCHAR(10),
    previous_review_status VARCHAR(20),
    review_status VARCHAR(20) NOT NULL,
    reviewed_value DOUBLE,
    reason_code VARCHAR(40),
    reason VARCHAR(500),
    qc_record_id BIGINT,
    reviewer_id BIGINT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_validity_review_rtd (rtd_id, created_at),
    INDEX idx_validity_review_device_time (device_id, data_time),
    INDEX idx_validity_review_reviewer (reviewer_id, created_at)
);

SET @review_index_exists = (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'device_data_rtd'
      AND index_name = 'idx_rtd_review_status'
);
SET @review_index_sql = IF(
    @review_index_exists = 0,
    'CREATE INDEX idx_rtd_review_status ON device_data_rtd (review_status, reviewed_at)',
    'SELECT 1'
);
PREPARE review_stmt FROM @review_index_sql;
EXECUTE review_stmt;
DEALLOCATE PREPARE review_stmt;
