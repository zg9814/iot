USE yunwei_platform_v3;

ALTER TABLE alarm_record
    ADD COLUMN task_id BIGINT AFTER handle_remark;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'alarm_record' AND index_name = 'idx_alarm_task') = 0,
    'CREATE INDEX idx_alarm_task ON alarm_record (task_id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
