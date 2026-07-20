USE yunwei_platform_v3;

DROP PROCEDURE IF EXISTS v3_add_column_if_missing;
DELIMITER //
CREATE PROCEDURE v3_add_column_if_missing(
    IN table_name_value VARCHAR(64),
    IN column_name_value VARCHAR(64),
    IN column_definition_value VARCHAR(1000)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = table_name_value
          AND column_name = column_name_value
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', table_name_value, '` ADD COLUMN `',
                          column_name_value, '` ', column_definition_value);
        PREPARE column_stmt FROM @ddl;
        EXECUTE column_stmt;
        DEALLOCATE PREPARE column_stmt;
    END IF;
END//
DELIMITER ;

CALL v3_add_column_if_missing('device', 'auto_qc_enabled',
                              'TINYINT DEFAULT 0 AFTER `standard_profile`');

CREATE TABLE IF NOT EXISTS qc_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT,
    device_id BIGINT NOT NULL,
    task_id BIGINT,
    plan_code VARCHAR(60) NOT NULL,
    plan_name VARCHAR(120) NOT NULL,
    qc_type VARCHAR(40) NOT NULL,
    factor_code VARCHAR(50) NOT NULL,
    standard_code VARCHAR(60) NOT NULL,
    performed_at DATETIME NOT NULL,
    expected_value DOUBLE,
    measured_value DOUBLE,
    calculated_value DOUBLE,
    metric_unit VARCHAR(30),
    acceptance_lower DOUBLE,
    acceptance_upper DOUBLE,
    check_upper_limit DOUBLE,
    drift_value DOUBLE,
    drift_limit DOUBLE,
    drift_result VARCHAR(20),
    result VARCHAR(20) NOT NULL,
    measurement_data TEXT,
    corrective_action VARCHAR(1000),
    retest_result VARCHAR(500),
    operator_id BIGINT,
    record_source VARCHAR(20) NOT NULL DEFAULT 'manual',
    source_data_id BIGINT,
    source_qn VARCHAR(20),
    calibration_type TINYINT,
    remark VARCHAR(1000),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_qc_due_lookup (device_id, plan_code, factor_code, performed_at),
    INDEX idx_qc_result_time (result, performed_at),
    INDEX idx_qc_task (task_id),
    UNIQUE KEY uk_qc_hj212_source (device_id, source_qn, factor_code)
);

CALL v3_add_column_if_missing('qc_record', 'check_upper_limit',
                              'DOUBLE AFTER `acceptance_upper`');
CALL v3_add_column_if_missing('qc_record', 'drift_value',
                              'DOUBLE AFTER `check_upper_limit`');
CALL v3_add_column_if_missing('qc_record', 'drift_limit',
                              'DOUBLE AFTER `drift_value`');
CALL v3_add_column_if_missing('qc_record', 'drift_result',
                              'VARCHAR(20) AFTER `drift_limit`');
CALL v3_add_column_if_missing('qc_record', 'record_source',
                              'VARCHAR(20) NOT NULL DEFAULT ''manual'' AFTER `operator_id`');
CALL v3_add_column_if_missing('qc_record', 'source_data_id',
                              'BIGINT AFTER `record_source`');
CALL v3_add_column_if_missing('qc_record', 'source_qn',
                              'VARCHAR(20) AFTER `source_data_id`');
CALL v3_add_column_if_missing('qc_record', 'calibration_type',
                              'TINYINT AFTER `source_qn`');

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'qc_record' AND index_name = 'uk_qc_hj212_source') = 0,
    'CREATE UNIQUE INDEX uk_qc_hj212_source ON qc_record (device_id, source_qn, factor_code)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

DROP PROCEDURE v3_add_column_if_missing;
