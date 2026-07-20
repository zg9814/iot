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
        SELECT 1 FROM information_schema.columns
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

CALL v3_add_column_if_missing('parameter_change_log', 'approval_status',
                              'VARCHAR(20) NOT NULL DEFAULT ''approved'' AFTER `changed_at`');
CALL v3_add_column_if_missing('parameter_change_log', 'reviewer_id',
                              'BIGINT AFTER `approval_status`');
CALL v3_add_column_if_missing('parameter_change_log', 'reviewed_at',
                              'DATETIME AFTER `reviewer_id`');
CALL v3_add_column_if_missing('parameter_change_log', 'review_remark',
                              'VARCHAR(500) AFTER `reviewed_at`');
CALL v3_add_column_if_missing('parameter_change_log', 'applied_at',
                              'DATETIME AFTER `review_remark`');

-- Existing rows predate the approval workflow and represent changes already made.
UPDATE parameter_change_log
SET applied_at = changed_at
WHERE approval_status = 'approved'
  AND reviewed_at IS NULL
  AND applied_at IS NULL;

SET @approval_index_exists = (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'parameter_change_log'
      AND index_name = 'idx_parameter_approval'
);
SET @approval_index_sql = IF(
    @approval_index_exists = 0,
    'CREATE INDEX idx_parameter_approval ON parameter_change_log (approval_status, reviewed_at)',
    'SELECT 1'
);
PREPARE approval_stmt FROM @approval_index_sql;
EXECUTE approval_stmt;
DEALLOCATE PREPARE approval_stmt;

SET @application_index_exists = (
    SELECT COUNT(*) FROM information_schema.statistics
    WHERE table_schema = DATABASE()
      AND table_name = 'parameter_change_log'
      AND index_name = 'idx_parameter_application'
);
SET @application_index_sql = IF(
    @application_index_exists = 0,
    'CREATE INDEX idx_parameter_application ON parameter_change_log (approval_status, applied_at)',
    'SELECT 1'
);
PREPARE application_stmt FROM @application_index_sql;
EXECUTE application_stmt;
DEALLOCATE PREPARE application_stmt;

DROP PROCEDURE v3_add_column_if_missing;
