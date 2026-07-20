USE yunwei_platform_v3;

-- HJ 915.3-2024: surface-water station outages require manual supplementary monitoring
-- unless sampling is impossible because of force majeure.
ALTER TABLE device_operation_event
    ADD COLUMN station_wide TINYINT NOT NULL DEFAULT 0 AFTER event_type,
    ADD COLUMN interruption_cause VARCHAR(40) AFTER station_wide,
    ADD COLUMN supplemental_monitoring_status VARCHAR(20) NOT NULL DEFAULT 'not_required' AFTER interruption_cause,
    ADD COLUMN supplemental_exemption_reason VARCHAR(1000) AFTER supplemental_monitoring_status,
    ADD INDEX idx_operation_supplemental (supplemental_monitoring_status, status);

CREATE TABLE IF NOT EXISTS supplementary_monitoring_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operation_event_id BIGINT NOT NULL,
    station_id BIGINT NOT NULL,
    task_id BIGINT,
    sampled_at DATETIME NOT NULL,
    sampling_location VARCHAR(300) NOT NULL,
    laboratory VARCHAR(300) NOT NULL,
    report_no VARCHAR(150) NOT NULL,
    items_json LONGTEXT NOT NULL,
    expected_factor_count INT NOT NULL,
    covered_factor_count INT NOT NULL,
    coverage_status VARCHAR(20) NOT NULL,
    missing_factor_codes VARCHAR(2000),
    review_status VARCHAR(20) NOT NULL,
    reviewer_id BIGINT,
    reviewed_at DATETIME,
    review_remark VARCHAR(1000),
    file_name VARCHAR(255) NOT NULL,
    file_path VARCHAR(255) NOT NULL,
    file_size BIGINT,
    operator_id BIGINT,
    remark VARCHAR(1000),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_supplementary_event_time (operation_event_id, sampled_at),
    INDEX idx_supplementary_station_time (station_id, sampled_at),
    INDEX idx_supplementary_review (review_status, created_at)
);
