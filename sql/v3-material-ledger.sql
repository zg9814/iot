USE yunwei_platform_v3;

CREATE TABLE IF NOT EXISTS material_item (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    category VARCHAR(30) NOT NULL,
    station_id BIGINT,
    device_id BIGINT,
    specification VARCHAR(120),
    unit VARCHAR(30) NOT NULL,
    batch_no VARCHAR(80),
    manufacturer VARCHAR(120),
    certificate_no VARCHAR(100),
    expiry_date DATE,
    stock_quantity DECIMAL(14,4) NOT NULL DEFAULT 0,
    min_stock DECIMAL(14,4) NOT NULL DEFAULT 0,
    storage_location VARCHAR(120),
    enabled TINYINT NOT NULL DEFAULT 1,
    remark VARCHAR(500),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_material_enabled_category (enabled, category),
    INDEX idx_material_station_device (station_id, device_id),
    INDEX idx_material_expiry (enabled, expiry_date)
);

CREATE TABLE IF NOT EXISTS material_transaction (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    material_id BIGINT NOT NULL,
    type VARCHAR(20) NOT NULL,
    quantity DECIMAL(14,4) NOT NULL,
    balance_after DECIMAL(14,4) NOT NULL,
    reason VARCHAR(500),
    task_id BIGINT,
    operator_id BIGINT,
    occurred_at DATETIME NOT NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_material_tx_material_time (material_id, occurred_at),
    INDEX idx_material_tx_task (task_id)
);
