-- 自定义报警规则按监测周期和统计值匹配，旧规则保持全部周期兼容。
ALTER TABLE alarm_rule
    ADD COLUMN data_type VARCHAR(20) NOT NULL DEFAULT '*' AFTER threshold,
    ADD COLUMN stat_type VARCHAR(20) NOT NULL DEFAULT '*' AFTER data_type;

UPDATE alarm_rule
SET data_type = '*'
WHERE data_type IS NULL OR TRIM(data_type) = '';

UPDATE alarm_rule
SET stat_type = '*'
WHERE stat_type IS NULL OR TRIM(stat_type) = '';
