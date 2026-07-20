-- V3 operation traceability migration. Run against yunwei_platform_v3 only.
ALTER TABLE task
    ADD COLUMN device_id BIGINT NULL AFTER station_id,
    ADD COLUMN operation_type VARCHAR(30) NULL AFTER equipment,
    ADD COLUMN source_type VARCHAR(30) DEFAULT 'manual' AFTER operation_type,
    ADD COLUMN source_id BIGINT NULL AFTER source_type,
    ADD COLUMN due_at DATETIME NULL AFTER next_execute_at,
    ADD COLUMN completed_at DATETIME NULL AFTER due_at;

ALTER TABLE task_execution
    ADD COLUMN action_taken TEXT NULL AFTER content,
    ADD COLUMN result VARCHAR(500) NULL AFTER action_taken,
    ADD COLUMN before_value DOUBLE NULL AFTER result,
    ADD COLUMN after_value DOUBLE NULL AFTER before_value,
    ADD COLUMN reference_value DOUBLE NULL AFTER after_value,
    ADD COLUMN restored TINYINT NULL AFTER reference_value,
    ADD COLUMN next_action VARCHAR(500) NULL AFTER restored;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'task' AND index_name = 'idx_task_device_status') = 0,
    'CREATE INDEX idx_task_device_status ON task (device_id, status)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'task' AND index_name = 'idx_task_due') = 0,
    'CREATE INDEX idx_task_due ON task (status, due_at)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'task' AND index_name = 'idx_task_source') = 0,
    'CREATE INDEX idx_task_source ON task (source_type, source_id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
