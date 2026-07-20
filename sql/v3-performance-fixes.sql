-- Apply once to the existing yunwei_platform_v3 database.
ALTER TABLE alarm_rule
    ADD INDEX idx_alarm_rule_lookup (enabled, factor_code, device_id, station_id);
