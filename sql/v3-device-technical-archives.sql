USE yunwei_platform_v3;

ALTER TABLE device
    ADD COLUMN manufacturer VARCHAR(150) AFTER auto_qc_enabled,
    ADD COLUMN model VARCHAR(100) AFTER manufacturer,
    ADD COLUMN serial_number VARCHAR(100) AFTER model,
    ADD COLUMN asset_code VARCHAR(100) AFTER serial_number,
    ADD COLUMN measurement_principle VARCHAR(200) AFTER asset_code,
    ADD COLUMN analysis_method VARCHAR(200) AFTER measurement_principle,
    ADD COLUMN measurement_range VARCHAR(100) AFTER analysis_method,
    ADD COLUMN installed_at DATE AFTER measurement_range,
    ADD COLUMN commissioned_at DATE AFTER installed_at,
    ADD COLUMN accepted_at DATE AFTER commissioned_at,
    ADD COLUMN asset_status VARCHAR(30) NOT NULL DEFAULT 'in_service' AFTER accepted_at,
    ADD COLUMN retired_at DATE AFTER asset_status;

CREATE TABLE IF NOT EXISTS device_certificate (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT,
    device_id BIGINT NOT NULL,
    certificate_type VARCHAR(40) NOT NULL,
    certificate_no VARCHAR(150) NOT NULL,
    issuing_organization VARCHAR(200) NOT NULL,
    issued_at DATE NOT NULL,
    valid_from DATE,
    expires_at DATE,
    result VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'active',
    scope VARCHAR(500),
    file_name VARCHAR(255) NOT NULL,
    file_path VARCHAR(255) NOT NULL,
    file_size BIGINT,
    operator_id BIGINT,
    invalidated_by BIGINT,
    invalidated_at DATETIME,
    invalid_reason VARCHAR(500),
    remark VARCHAR(1000),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_certificate_device_type (device_id, certificate_type, status),
    INDEX idx_certificate_expiry (status, expires_at),
    INDEX idx_certificate_station (station_id, created_at)
);
