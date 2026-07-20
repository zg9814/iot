USE yunwei_platform_v3;

CREATE TABLE IF NOT EXISTS station_access_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT NOT NULL,
    task_id BIGINT,
    visitor_name VARCHAR(100) NOT NULL,
    organization VARCHAR(150),
    contact VARCHAR(60),
    entry_at DATETIME NOT NULL,
    exit_at DATETIME,
    reason VARCHAR(500) NOT NULL,
    escort_name VARCHAR(100),
    operator_id BIGINT,
    remark VARCHAR(500),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_access_station_entry (station_id, entry_at),
    INDEX idx_access_open (exit_at, entry_at),
    INDEX idx_access_task (task_id)
);

CREATE TABLE IF NOT EXISTS parameter_change_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT,
    device_id BIGINT NOT NULL,
    task_id BIGINT,
    qc_record_id BIGINT,
    factor_code VARCHAR(50),
    parameter_name VARCHAR(120) NOT NULL,
    parameter_unit VARCHAR(30),
    before_value VARCHAR(255) NOT NULL,
    after_value VARCHAR(255) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    changed_at DATETIME NOT NULL,
    approval_status VARCHAR(20) NOT NULL DEFAULT 'approved',
    reviewer_id BIGINT,
    reviewed_at DATETIME,
    review_remark VARCHAR(500),
    applied_at DATETIME,
    verification_result VARCHAR(20) NOT NULL DEFAULT 'pending',
    operator_id BIGINT,
    remark VARCHAR(1000),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_parameter_device_time (device_id, changed_at),
    INDEX idx_parameter_approval (approval_status, reviewed_at),
    INDEX idx_parameter_application (approval_status, applied_at),
    INDEX idx_parameter_verification (verification_result, changed_at),
    INDEX idx_parameter_task (task_id),
    INDEX idx_parameter_qc (qc_record_id)
);

CREATE TABLE IF NOT EXISTS waste_liquid_inventory (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT NOT NULL,
    waste_type VARCHAR(100) NOT NULL,
    unit VARCHAR(20) NOT NULL,
    quantity DECIMAL(14,4) NOT NULL DEFAULT 0,
    storage_capacity DECIMAL(14,4),
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_waste_inventory (station_id, waste_type, unit)
);

CREATE TABLE IF NOT EXISTS waste_liquid_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT NOT NULL,
    device_id BIGINT,
    task_id BIGINT,
    action VARCHAR(20) NOT NULL,
    waste_type VARCHAR(100) NOT NULL,
    quantity DECIMAL(14,4) NOT NULL,
    unit VARCHAR(20) NOT NULL,
    balance_after DECIMAL(14,4) NOT NULL,
    container_no VARCHAR(100),
    destination VARCHAR(200),
    manifest_no VARCHAR(100),
    receiver VARCHAR(100),
    occurred_at DATETIME NOT NULL,
    operator_id BIGINT,
    remark VARCHAR(1000),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_waste_station_time (station_id, occurred_at),
    INDEX idx_waste_device_time (device_id, occurred_at),
    INDEX idx_waste_task (task_id)
);
