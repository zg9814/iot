-- V3 monitoring standards migration. Run against yunwei_platform_v3 only.
ALTER TABLE device
    ADD COLUMN monitoring_mode VARCHAR(30) NULL AFTER type,
    ADD COLUMN standard_profile VARCHAR(60) NULL AFTER monitoring_mode;

ALTER TABLE alarm_record
    ADD COLUMN alarm_source VARCHAR(20) DEFAULT 'legacy' AFTER threshold_value,
    ADD COLUMN standard_code VARCHAR(60) NULL AFTER alarm_source,
    ADD COLUMN standard_level VARCHAR(30) NULL AFTER standard_code,
    ADD COLUMN data_type VARCHAR(20) NULL AFTER standard_level,
    ADD COLUMN stat_type VARCHAR(20) NULL AFTER data_type;

CREATE TABLE IF NOT EXISTS monitoring_standard_profile (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(60) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    monitoring_mode VARCHAR(30) NOT NULL,
    standard_code VARCHAR(60) NOT NULL,
    standard_level VARCHAR(30),
    description VARCHAR(500),
    enabled TINYINT DEFAULT 1
);

CREATE TABLE IF NOT EXISTS monitoring_standard_rule (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    profile_code VARCHAR(60) NOT NULL,
    profile_name VARCHAR(120) NOT NULL,
    monitoring_mode VARCHAR(30) NOT NULL,
    standard_code VARCHAR(60) NOT NULL,
    standard_level VARCHAR(30),
    factor_code VARCHAR(50) NOT NULL,
    data_type VARCHAR(20) NOT NULL,
    stat_type VARCHAR(20),
    alarm_type VARCHAR(20) NOT NULL,
    threshold DOUBLE NOT NULL,
    unit VARCHAR(30),
    effective_from DATE,
    effective_to DATE,
    enabled TINYINT DEFAULT 1,
    remark VARCHAR(255),
    UNIQUE KEY uk_standard_rule (profile_code, factor_code, data_type, stat_type, alarm_type),
    INDEX idx_standard_match (profile_code, enabled, factor_code, data_type)
);

-- Seed rows are kept in src/main/resources/schema.sql as the single source of
-- truth. After this migration, run that schema file against the same V3 database;
-- its CREATE/INSERT IGNORE statements are idempotent and will load the profiles.

UPDATE factor SET name='浊度', unit='NTU' WHERE code='w01003';
UPDATE factor SET name='水温', unit='℃' WHERE code='w01010';
UPDATE factor SET name='悬浮物', unit='mg/L' WHERE code='w01012';
INSERT INTO factor (code, name, unit, alarm_upper, alarm_lower, device_type, sort_order)
VALUES ('w01014', '电导率', 'μS/cm', 2000, NULL, 'water', 10),
       ('w01019', '高锰酸盐指数', 'mg/L', NULL, NULL, 'water', 11)
ON DUPLICATE KEY UPDATE name=VALUES(name), unit=VALUES(unit);
