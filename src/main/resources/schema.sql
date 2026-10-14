-- 用户表
CREATE TABLE IF NOT EXISTS sys_user (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(50) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    real_name VARCHAR(50),
    role VARCHAR(20) NOT NULL DEFAULT 'user',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

-- 站点表
CREATE TABLE IF NOT EXISTS station (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    location VARCHAR(255),
    equipment VARCHAR(255),
    operator VARCHAR(50),
    phone VARCHAR(20),
    project_id BIGINT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

-- 设备表
CREATE TABLE IF NOT EXISTS device (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    mn VARCHAR(50) NOT NULL UNIQUE,
    type VARCHAR(20) NOT NULL,
    monitoring_mode VARCHAR(30),
    water_body_type VARCHAR(30),
    standard_profile VARCHAR(60),
    auto_qc_enabled TINYINT DEFAULT 0,
    manufacturer VARCHAR(150),
    model VARCHAR(100),
    serial_number VARCHAR(100),
    asset_code VARCHAR(100),
    measurement_principle VARCHAR(200),
    analysis_method VARCHAR(200),
    measurement_range VARCHAR(100),
    installed_at DATE,
    commissioned_at DATE,
    accepted_at DATE,
    asset_status VARCHAR(30) NOT NULL DEFAULT 'in_service',
    retired_at DATE,
    station_id BIGINT,
    ip_address VARCHAR(50),
    port INT,
    protocol VARCHAR(20) DEFAULT 'HJ212',
    status VARCHAR(20) DEFAULT 'offline',
    last_online_at DATETIME,
    remark VARCHAR(255),
    latitude DOUBLE,
    longitude DOUBLE,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

UPDATE device
SET water_body_type = 'river'
WHERE monitoring_mode = 'surface_water'
  AND (water_body_type IS NULL OR water_body_type = '');

-- 兼容标准化升级前仅使用 type=air 标识的环境空气设备。
UPDATE device
SET monitoring_mode = 'ambient_air'
WHERE LOWER(type) = 'air'
  AND (monitoring_mode IS NULL OR monitoring_mode = '');

-- 原始数据表
CREATE TABLE IF NOT EXISTS device_data (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_id BIGINT NOT NULL,
    mn VARCHAR(50),
    data_time DATETIME NOT NULL,
    cn_code VARCHAR(10),
    data_type VARCHAR(20),
    flag VARCHAR(10),
    raw_message TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_device_time (device_id, data_time),
    INDEX idx_device_type_time (device_id, data_type, data_time),
    INDEX idx_data_type (data_type)
);

-- 因子数据表
CREATE TABLE IF NOT EXISTS device_data_rtd (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    data_id BIGINT,
    device_id BIGINT NOT NULL,
    factor_code VARCHAR(50) NOT NULL,
    factor_value DOUBLE,
    factor_flag VARCHAR(10),
    data_type VARCHAR(20),
    stat_type VARCHAR(20),
    data_time DATETIME NOT NULL,
    sample_count INT,
    window_start DATETIME,
    window_end DATETIME,
    calculation_basis VARCHAR(160),
    review_status VARCHAR(20) NOT NULL DEFAULT 'unreviewed',
    reviewed_value DOUBLE,
    review_reason_code VARCHAR(40),
    review_reason VARCHAR(500),
    review_qc_record_id BIGINT,
    reviewed_by BIGINT,
    reviewed_at DATETIME,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_data_id (data_id),
    INDEX idx_device_factor_time (device_id, factor_code, data_time),
    INDEX idx_device_type_time (device_id, data_type, data_time),
    INDEX idx_device_type_factor_time (device_id, data_type, factor_code, data_time),
    INDEX idx_rtd_review_status (review_status, reviewed_at),
    INDEX idx_data_type (data_type)
);

CREATE TABLE IF NOT EXISTS data_validity_review (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    rtd_id BIGINT NOT NULL,
    data_id BIGINT,
    device_id BIGINT NOT NULL,
    factor_code VARCHAR(50) NOT NULL,
    data_type VARCHAR(20),
    stat_type VARCHAR(20),
    data_time DATETIME NOT NULL,
    original_value DOUBLE,
    original_flag VARCHAR(10),
    previous_review_status VARCHAR(20),
    review_status VARCHAR(20) NOT NULL,
    reviewed_value DOUBLE,
    reason_code VARCHAR(40),
    reason VARCHAR(500),
    qc_record_id BIGINT,
    reviewer_id BIGINT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_validity_review_rtd (rtd_id, created_at),
    INDEX idx_validity_review_device_time (device_id, data_time),
    INDEX idx_validity_review_reviewer (reviewer_id, created_at)
);

-- 因子配置表
CREATE TABLE IF NOT EXISTS factor (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(50) NOT NULL UNIQUE,
    name VARCHAR(100) NOT NULL,
    unit VARCHAR(20),
    standard_value DOUBLE,
    alarm_upper DOUBLE,
    alarm_lower DOUBLE,
    device_type VARCHAR(20),
    enabled TINYINT DEFAULT 1,
    sort_order INT DEFAULT 0,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

-- 项目表
CREATE TABLE IF NOT EXISTS project (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    manager VARCHAR(50),
    start_date DATE,
    end_date DATE,
    status VARCHAR(20) DEFAULT 'active',
    description TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

-- 项目站点关联
CREATE TABLE IF NOT EXISTS project_station (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id BIGINT NOT NULL,
    station_id BIGINT NOT NULL
);

-- 人员表
CREATE TABLE IF NOT EXISTS member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT,
    name VARCHAR(50) NOT NULL,
    position VARCHAR(50),
    phone VARCHAR(20),
    email VARCHAR(100),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_member_user (user_id)
);

-- 项目人员关联
CREATE TABLE IF NOT EXISTS project_member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    role VARCHAR(20)
);

-- 站点人员关联
CREATE TABLE IF NOT EXISTS station_member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    is_primary TINYINT(1) NOT NULL DEFAULT 0,
    UNIQUE KEY uk_station_member (station_id, member_id),
    INDEX idx_station_member_member (member_id, station_id)
);

-- 设备人员关联；设备负责人优先于站点负责人参与自动派单
CREATE TABLE IF NOT EXISTS device_member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    is_primary TINYINT(1) NOT NULL DEFAULT 0,
    UNIQUE KEY uk_device_member (device_id, member_id),
    INDEX idx_device_member_member (member_id, device_id)
);

-- 任务表
CREATE TABLE IF NOT EXISTS task (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    type VARCHAR(30) NOT NULL,
    title VARCHAR(200) NOT NULL,
    parent_id BIGINT,
    station_id BIGINT,
    device_id BIGINT,
    equipment VARCHAR(255),
    operation_type VARCHAR(30),
    source_type VARCHAR(30) DEFAULT 'manual',
    source_id BIGINT,
    content TEXT,
    price DOUBLE,
    frequency VARCHAR(50),
    creator_id BIGINT,
    assignee_id BIGINT,
    status VARCHAR(20) DEFAULT 'pending',
    reject_reason VARCHAR(500),
    actual_price DOUBLE,
    next_execute_at DATETIME,
    due_at DATETIME,
    completed_at DATETIME,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_task_created (created_at),
    INDEX idx_task_assignee_created (assignee_id, created_at),
    INDEX idx_task_parent_created (parent_id, created_at),
    INDEX idx_task_device_status (device_id, status),
    INDEX idx_task_source (source_type, source_id),
    INDEX idx_task_scheduler (type, status, next_execute_at),
    INDEX idx_task_due (status, due_at)
);

-- 审批记录
CREATE TABLE IF NOT EXISTS task_approval (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    approver_id BIGINT,
    action VARCHAR(20),
    reason VARCHAR(500),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_task_approval_task_created (task_id, created_at)
);

-- 执行记录
CREATE TABLE IF NOT EXISTS task_execution (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    executor_id BIGINT,
    execute_time DATETIME,
    content TEXT,
    action_taken TEXT,
    result VARCHAR(500),
    before_value DOUBLE,
    after_value DOUBLE,
    reference_value DOUBLE,
    restored TINYINT,
    next_action VARCHAR(500),
    checklist_code VARCHAR(80),
    checklist_name VARCHAR(160),
    checklist_data LONGTEXT,
    checklist_total_count INT,
    checklist_abnormal_count INT,
    checklist_unresolved_count INT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_task_execution_task_created (task_id, created_at)
);

-- 任务附件
CREATE TABLE IF NOT EXISTS task_attachment (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    execution_id BIGINT,
    file_name VARCHAR(255),
    file_path VARCHAR(500),
    file_size BIGINT,
    uploader_id BIGINT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_task_attachment_task_created (task_id, created_at)
);

-- 运维记录
CREATE TABLE IF NOT EXISTS record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(200),
    type VARCHAR(20),
    project_id BIGINT,
    task_id BIGINT,
    uploader VARCHAR(50),
    file_name VARCHAR(255),
    file_path VARCHAR(500),
    file_size BIGINT,
    description TEXT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP
);

-- 报警规则
CREATE TABLE IF NOT EXISTS alarm_rule (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    station_id BIGINT,
    device_id BIGINT,
    factor_code VARCHAR(50),
    alarm_type VARCHAR(20) NOT NULL,
    threshold DOUBLE,
    data_type VARCHAR(20) NOT NULL DEFAULT '*',
    stat_type VARCHAR(20) NOT NULL DEFAULT '*',
    duration INT DEFAULT 60,
    enabled TINYINT DEFAULT 1,
    notify_method VARCHAR(50),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_alarm_rule_lookup (enabled, factor_code, device_id, station_id)
);

-- 报警记录
CREATE TABLE IF NOT EXISTS alarm_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_id BIGINT,
    factor_code VARCHAR(50),
    alarm_type VARCHAR(20) NOT NULL,
    alarm_value DOUBLE,
    threshold_value DOUBLE,
    alarm_source VARCHAR(20) DEFAULT 'legacy',
    standard_code VARCHAR(60),
    standard_level VARCHAR(30),
    data_type VARCHAR(20),
    stat_type VARCHAR(20),
    data_time DATETIME,
    status VARCHAR(20) DEFAULT 'active',
    handler_id BIGINT,
    handle_time DATETIME,
    handle_remark VARCHAR(500),
    task_id BIGINT,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_status (status),
    INDEX idx_device (device_id),
    INDEX idx_alarm_task (task_id)
);

-- 监测标准档案。排放类档案不预置通用限值，应按许可证或地方标准配置。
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

-- 监测标准规则。环境质量、污染源排放和不同统计周期必须使用不同档案。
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

INSERT IGNORE INTO monitoring_standard_profile
(code, name, monitoring_mode, standard_code, standard_level, description, enabled) VALUES
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）', 'ambient_air', 'GB 3095-2026', '二级', '环境空气质量评价；颗粒物采用2030年底前过渡限值。', 1),
('surface_water_river_i', '地表水河流 I 类', 'surface_water', 'GB 3838-2002', 'I类', '河流断面标准；总磷采用河流限值。', 1),
('surface_water_river_ii', '地表水河流 II 类', 'surface_water', 'GB 3838-2002', 'II类', '河流断面标准；总磷采用河流限值。', 1),
('surface_water_river_iii', '地表水河流 III 类', 'surface_water', 'GB 3838-2002', 'III类', '河流断面标准；总磷采用河流限值。', 1),
('surface_water_river_iv', '地表水河流 IV 类', 'surface_water', 'GB 3838-2002', 'IV类', '河流断面标准；总磷采用河流限值。', 1),
('surface_water_river_v', '地表水河流 V 类', 'surface_water', 'GB 3838-2002', 'V类', '河流断面标准；总磷采用河流限值。', 1),
('surface_water_lake_reservoir_i', '地表水湖库 I 类', 'surface_water', 'GB 3838-2002', 'I类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('surface_water_lake_reservoir_ii', '地表水湖库 II 类', 'surface_water', 'GB 3838-2002', 'II类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('surface_water_lake_reservoir_iii', '地表水湖库 III 类', 'surface_water', 'GB 3838-2002', 'III类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('surface_water_lake_reservoir_iv', '地表水湖库 IV 类', 'surface_water', 'GB 3838-2002', 'IV类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('surface_water_lake_reservoir_v', '地表水湖库 V 类', 'surface_water', 'GB 3838-2002', 'V类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('emission_air_permit', '固定污染源（按许可证/地方标准）', 'emission_air', '排污许可证/适用排放标准', '自定义', '不预置通用数值，请在设备因子中配置适用限值。', 1),
('wastewater_permit', '废水排放口（按许可证/行业标准）', 'wastewater', '排污许可证/适用排放标准', '自定义', '不预置通用数值，请在设备因子中配置适用限值。', 1);

INSERT IGNORE INTO monitoring_standard_rule
(profile_code, profile_name, monitoring_mode, standard_code, standard_level, factor_code, data_type, stat_type, alarm_type, threshold, unit, effective_from, effective_to, remark) VALUES
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21026','hourly','Avg','upper',0.15,'mg/m³','2026-03-01','2030-12-31','1小时平均'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21026','daily','Avg','upper',0.05,'mg/m³','2026-03-01','2030-12-31','24小时平均'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21004','hourly','Avg','upper',0.20,'mg/m³','2026-03-01','2030-12-31','1小时平均'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21004','daily','Avg','upper',0.05,'mg/m³','2026-03-01','2030-12-31','24小时平均'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21005','hourly','Avg','upper',10.0,'mg/m³','2026-03-01','2030-12-31','1小时平均'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21005','daily','Avg','upper',4.0,'mg/m³','2026-03-01','2030-12-31','24小时平均'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21007','hourly','Avg','upper',0.20,'mg/m³','2026-03-01','2030-12-31','1小时平均'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a05024','hourly','Avg','upper',0.20,'mg/m³','2026-03-01','2030-12-31','兼容设备臭氧编码'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21007','rolling_8h','Avg','upper',0.16,'mg/m³','2026-03-01','2030-12-31','日最大8小时平均二级限值；每窗口至少6个有效小时值'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a05024','rolling_8h','Avg','upper',0.16,'mg/m³','2026-03-01','2030-12-31','兼容设备臭氧编码；每窗口至少6个有效小时值'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a34002','daily','Avg','upper',0.10,'mg/m³','2026-03-01','2030-12-31','24小时平均过渡限值'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a34004','daily','Avg','upper',0.05,'mg/m³','2026-03-01','2030-12-31','24小时平均过渡限值');

INSERT IGNORE INTO monitoring_standard_rule
(profile_code, profile_name, monitoring_mode, standard_code, standard_level, factor_code, data_type, stat_type, alarm_type, threshold, unit, effective_from, effective_to, remark) VALUES
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21026','daily_eval','Avg','upper',0.05,'mg/m³','2026-03-01','2030-12-31','自动日评价；至少20个有效小时值'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21004','daily_eval','Avg','upper',0.05,'mg/m³','2026-03-01','2030-12-31','自动日评价；至少20个有效小时值'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21005','daily_eval','Avg','upper',4.0,'mg/m³','2026-03-01','2030-12-31','自动日评价；至少20个有效小时值'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a34002','daily_eval','Avg','upper',0.10,'mg/m³','2026-03-01','2030-12-31','自动日评价；至少20个有效小时值；过渡限值'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a34004','daily_eval','Avg','upper',0.05,'mg/m³','2026-03-01','2030-12-31','自动日评价；至少20个有效小时值；过渡限值'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a21007','daily_eval','Max8h','upper',0.16,'mg/m³','2026-03-01','2030-12-31','O3日最大8小时平均；通常至少14个有效窗口'),
('ambient_air_gb3095_2026_ii_transition','环境空气二级（2026-2030过渡）','ambient_air','GB 3095-2026','二级','a05024','daily_eval','Max8h','upper',0.16,'mg/m³','2026-03-01','2030-12-31','兼容设备臭氧编码；通常至少14个有效窗口');

INSERT IGNORE INTO monitoring_standard_rule
(profile_code, profile_name, monitoring_mode, standard_code, standard_level, factor_code, data_type, stat_type, alarm_type, threshold, unit, effective_from, remark) VALUES
('surface_water_river_i','地表水河流 I 类','surface_water','GB 3838-2002','I类','w01001','hourly','Avg','lower',6,'','2002-06-01','pH下限'),
('surface_water_river_i','地表水河流 I 类','surface_water','GB 3838-2002','I类','w01001','hourly','Avg','upper',9,'','2002-06-01','pH上限'),
('surface_water_river_i','地表水河流 I 类','surface_water','GB 3838-2002','I类','w01009','hourly','Avg','lower',7.5,'mg/L','2002-06-01','溶解氧下限'),
('surface_water_river_i','地表水河流 I 类','surface_water','GB 3838-2002','I类','w01019','hourly','Avg','upper',2,'mg/L','2002-06-01','高锰酸盐指数'),
('surface_water_river_i','地表水河流 I 类','surface_water','GB 3838-2002','I类','w01018','hourly','Avg','upper',15,'mg/L','2002-06-01','化学需氧量'),
('surface_water_river_i','地表水河流 I 类','surface_water','GB 3838-2002','I类','w21003','hourly','Avg','upper',0.15,'mg/L','2002-06-01','氨氮'),
('surface_water_river_i','地表水河流 I 类','surface_water','GB 3838-2002','I类','w21011','hourly','Avg','upper',0.02,'mg/L','2002-06-01','河流总磷'),
('surface_water_river_ii','地表水河流 II 类','surface_water','GB 3838-2002','II类','w01001','hourly','Avg','lower',6,'','2002-06-01','pH下限'),
('surface_water_river_ii','地表水河流 II 类','surface_water','GB 3838-2002','II类','w01001','hourly','Avg','upper',9,'','2002-06-01','pH上限'),
('surface_water_river_ii','地表水河流 II 类','surface_water','GB 3838-2002','II类','w01009','hourly','Avg','lower',6,'mg/L','2002-06-01','溶解氧下限'),
('surface_water_river_ii','地表水河流 II 类','surface_water','GB 3838-2002','II类','w01019','hourly','Avg','upper',4,'mg/L','2002-06-01','高锰酸盐指数'),
('surface_water_river_ii','地表水河流 II 类','surface_water','GB 3838-2002','II类','w01018','hourly','Avg','upper',15,'mg/L','2002-06-01','化学需氧量'),
('surface_water_river_ii','地表水河流 II 类','surface_water','GB 3838-2002','II类','w21003','hourly','Avg','upper',0.5,'mg/L','2002-06-01','氨氮'),
('surface_water_river_ii','地表水河流 II 类','surface_water','GB 3838-2002','II类','w21011','hourly','Avg','upper',0.1,'mg/L','2002-06-01','河流总磷'),
('surface_water_river_iii','地表水河流 III 类','surface_water','GB 3838-2002','III类','w01001','hourly','Avg','lower',6,'','2002-06-01','pH下限'),
('surface_water_river_iii','地表水河流 III 类','surface_water','GB 3838-2002','III类','w01001','hourly','Avg','upper',9,'','2002-06-01','pH上限'),
('surface_water_river_iii','地表水河流 III 类','surface_water','GB 3838-2002','III类','w01009','hourly','Avg','lower',5,'mg/L','2002-06-01','溶解氧下限'),
('surface_water_river_iii','地表水河流 III 类','surface_water','GB 3838-2002','III类','w01019','hourly','Avg','upper',6,'mg/L','2002-06-01','高锰酸盐指数'),
('surface_water_river_iii','地表水河流 III 类','surface_water','GB 3838-2002','III类','w01018','hourly','Avg','upper',20,'mg/L','2002-06-01','化学需氧量'),
('surface_water_river_iii','地表水河流 III 类','surface_water','GB 3838-2002','III类','w21003','hourly','Avg','upper',1.0,'mg/L','2002-06-01','氨氮'),
('surface_water_river_iii','地表水河流 III 类','surface_water','GB 3838-2002','III类','w21011','hourly','Avg','upper',0.2,'mg/L','2002-06-01','河流总磷'),
('surface_water_river_iv','地表水河流 IV 类','surface_water','GB 3838-2002','IV类','w01001','hourly','Avg','lower',6,'','2002-06-01','pH下限'),
('surface_water_river_iv','地表水河流 IV 类','surface_water','GB 3838-2002','IV类','w01001','hourly','Avg','upper',9,'','2002-06-01','pH上限'),
('surface_water_river_iv','地表水河流 IV 类','surface_water','GB 3838-2002','IV类','w01009','hourly','Avg','lower',3,'mg/L','2002-06-01','溶解氧下限'),
('surface_water_river_iv','地表水河流 IV 类','surface_water','GB 3838-2002','IV类','w01019','hourly','Avg','upper',10,'mg/L','2002-06-01','高锰酸盐指数'),
('surface_water_river_iv','地表水河流 IV 类','surface_water','GB 3838-2002','IV类','w01018','hourly','Avg','upper',30,'mg/L','2002-06-01','化学需氧量'),
('surface_water_river_iv','地表水河流 IV 类','surface_water','GB 3838-2002','IV类','w21003','hourly','Avg','upper',1.5,'mg/L','2002-06-01','氨氮'),
('surface_water_river_iv','地表水河流 IV 类','surface_water','GB 3838-2002','IV类','w21011','hourly','Avg','upper',0.3,'mg/L','2002-06-01','河流总磷'),
('surface_water_river_v','地表水河流 V 类','surface_water','GB 3838-2002','V类','w01001','hourly','Avg','lower',6,'','2002-06-01','pH下限'),
('surface_water_river_v','地表水河流 V 类','surface_water','GB 3838-2002','V类','w01001','hourly','Avg','upper',9,'','2002-06-01','pH上限'),
('surface_water_river_v','地表水河流 V 类','surface_water','GB 3838-2002','V类','w01009','hourly','Avg','lower',2,'mg/L','2002-06-01','溶解氧下限'),
('surface_water_river_v','地表水河流 V 类','surface_water','GB 3838-2002','V类','w01019','hourly','Avg','upper',15,'mg/L','2002-06-01','高锰酸盐指数'),
('surface_water_river_v','地表水河流 V 类','surface_water','GB 3838-2002','V类','w01018','hourly','Avg','upper',40,'mg/L','2002-06-01','化学需氧量'),
('surface_water_river_v','地表水河流 V 类','surface_water','GB 3838-2002','V类','w21003','hourly','Avg','upper',2.0,'mg/L','2002-06-01','氨氮'),
('surface_water_river_v','地表水河流 V 类','surface_water','GB 3838-2002','V类','w21011','hourly','Avg','upper',0.4,'mg/L','2002-06-01','河流总磷');

INSERT IGNORE INTO monitoring_standard_rule
(profile_code, profile_name, monitoring_mode, standard_code, standard_level, factor_code,
 data_type, stat_type, alarm_type, threshold, unit, effective_from, effective_to, enabled, remark)
SELECT CONCAT('surface_water_lake_reservoir_',
              SUBSTRING(profile_code, LENGTH('surface_water_river_') + 1)),
       REPLACE(profile_name, '地表水河流', '地表水湖库'),
       monitoring_mode, standard_code, standard_level, factor_code,
       data_type, stat_type, alarm_type,
       CASE
           WHEN factor_code = 'w21011' THEN CASE standard_level
               WHEN 'I类' THEN 0.01
               WHEN 'II类' THEN 0.025
               WHEN 'III类' THEN 0.05
               WHEN 'IV类' THEN 0.1
               ELSE 0.2
           END
           ELSE threshold
       END,
       unit, effective_from, effective_to, enabled,
       CASE WHEN factor_code = 'w21011' THEN '湖库总磷' ELSE remark END
FROM monitoring_standard_rule
WHERE profile_code LIKE 'surface_water_river_%';

-- 初始化管理员账号
INSERT IGNORE INTO sys_user (username, password, real_name, role) VALUES ('admin', '$2b$10$W5K4zW/NXx8qzBkjaSsypee.TG25CVBE./nH0wL5tAMyscTEWDEt6', '系统管理员', 'admin');

-- 预置常用因子（水监测项目采用 HJ 1404-2024 编码，透明度为扩展采集项）
INSERT IGNORE INTO factor (code, name, unit, alarm_upper, alarm_lower, device_type, sort_order) VALUES
('w01018', 'COD', 'mg/L', 100, NULL, 'water', 1),
('w21003', '氨氮', 'mg/L', 15, NULL, 'water', 2),
('w21011', '总磷', 'mg/L', 0.5, NULL, 'water', 3),
('w21001', '总氮', 'mg/L', 15, NULL, 'water', 4),
('w01001', 'pH', '', 9, 6, 'water', 5),
('w01009', '溶解氧', 'mg/L', NULL, 2, 'water', 6),
('w01003', '浊度', 'NTU', 100, NULL, 'water', 7),
('w01010', '水温', '℃', 40, NULL, 'water', 8),
('w01012', '悬浮物', 'mg/L', 100, NULL, 'water', 9),
('w01014', '电导率', 'μS/cm', 2000, NULL, 'water', 10),
('w01019', '高锰酸盐指数', 'mg/L', NULL, NULL, 'water', 11),
('w01016', '叶绿素a', 'mg/L', NULL, NULL, 'water', 12),
('water_sd', '透明度（扩展采集项）', 'm', NULL, NULL, 'water', 13),
('a01001', '温度', '℃', NULL, NULL, 'air', 1),
('a01002', '湿度', '%', NULL, NULL, 'air', 2),
('a01006', '气压', 'kPa', NULL, NULL, 'air', 3),
('a01007', '风速', 'm/s', NULL, NULL, 'air', 4),
('a01008', '风向', '°', NULL, NULL, 'air', 5),
('a05024', 'O3', 'mg/m³', 0.2, NULL, 'air', 6),
('a21001', '氨', 'mg/m³', NULL, NULL, 'air', 7),
('a21002', 'NOx', 'mg/m³', NULL, NULL, 'air', 8),
('a21003', 'NO', 'mg/m³', NULL, NULL, 'air', 9),
('a21004', 'NO2', 'mg/m³', 0.2, NULL, 'air', 10),
('a21005', 'CO', 'mg/m³', 4, NULL, 'air', 11),
('a21006', '颗粒物', 'mg/m³', NULL, NULL, 'air', 12),
('a21007', 'O3', 'mg/m³', 0.2, NULL, 'air', 13),
('a21026', 'SO2', 'mg/m³', 0.15, NULL, 'air', 14),
('a34002', 'PM10', 'mg/m³', 0.10, NULL, 'air', 15),
('a34004', 'PM2.5', 'mg/m³', 0.05, NULL, 'air', 16);

-- 统一升级颗粒物限值为 GB 3095-2026 过渡期二级限值
UPDATE factor SET standard_value = 0.10, alarm_upper = 0.10 WHERE code = 'a34002' AND (alarm_upper = 0.15 OR standard_value = 0.15);
UPDATE factor SET standard_value = 0.05, alarm_upper = 0.05 WHERE code = 'a34004' AND (alarm_upper = 0.075 OR standard_value = 0.075);

-- 设备因子配置（每台设备自定义单位/报警阈值）
CREATE TABLE IF NOT EXISTS device_factor (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_id BIGINT NOT NULL,
    factor_code VARCHAR(50) NOT NULL,
    unit VARCHAR(50),
    alarm_upper DOUBLE,
    alarm_lower DOUBLE,
    enabled TINYINT DEFAULT 1,
    UNIQUE KEY uk_device_factor (device_id, factor_code)
);

-- 标准物质、试剂、耗材和备件主档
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

-- 库存流水：quantity 为本次库存变化量，盘点也保留差额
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

-- 空气站、水站结构化质量控制记录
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

-- 站房人员进出记录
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

-- 仪器关键参数设置和变更记录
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

-- 设备停运、故障、备用/更换与恢复备案闭环
CREATE TABLE IF NOT EXISTS device_operation_event (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT,
    device_id BIGINT NOT NULL,
    task_id BIGINT,
    event_type VARCHAR(40) NOT NULL,
    station_wide TINYINT NOT NULL DEFAULT 0,
    interruption_cause VARCHAR(40),
    supplemental_monitoring_status VARCHAR(20) NOT NULL DEFAULT 'not_required',
    supplemental_exemption_reason VARCHAR(1000),
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(30) NOT NULL,
    approval_status VARCHAR(20) NOT NULL,
    planned_start DATETIME,
    planned_end DATETIME,
    actual_start DATETIME,
    actual_end DATETIME,
    substitute_name VARCHAR(150),
    substitute_mn VARCHAR(100),
    substitute_model VARCHAR(100),
    substitute_serial VARCHAR(100),
    reviewer_id BIGINT,
    reviewed_at DATETIME,
    review_remark VARCHAR(500),
    recovery_qc_record_id BIGINT,
    recovery_result VARCHAR(20) NOT NULL DEFAULT 'pending',
    filing_required TINYINT NOT NULL DEFAULT 0,
    filing_deadline DATETIME,
    filing_status VARCHAR(20) NOT NULL DEFAULT 'not_required',
    filed_at DATETIME,
    filing_reference VARCHAR(200),
    filing_remark VARCHAR(500),
    operator_id BIGINT,
    remark VARCHAR(1000),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_operation_device_time (device_id, created_at),
    INDEX idx_operation_station_status (station_id, status),
    INDEX idx_operation_approval (approval_status, created_at),
    INDEX idx_operation_filing (filing_status, filing_deadline),
    INDEX idx_operation_supplemental (supplemental_monitoring_status, status),
    INDEX idx_operation_task (task_id),
    INDEX idx_operation_recovery_qc (recovery_qc_record_id)
);

-- 地表水站整站停运期间人工补充监测及审核记录（HJ 915.3-2024）
CREATE TABLE IF NOT EXISTS supplementary_monitoring_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operation_event_id BIGINT NOT NULL,
    station_id BIGINT NOT NULL,
    task_id BIGINT,
    sampled_at DATETIME NOT NULL,
    sampling_location VARCHAR(300) NOT NULL,
    laboratory VARCHAR(300) NOT NULL,
    report_no VARCHAR(150) NOT NULL,
    items_json LONGTEXT NOT NULL,
    expected_factor_count INT NOT NULL,
    covered_factor_count INT NOT NULL,
    coverage_status VARCHAR(20) NOT NULL,
    missing_factor_codes VARCHAR(2000),
    review_status VARCHAR(20) NOT NULL,
    reviewer_id BIGINT,
    reviewed_at DATETIME,
    review_remark VARCHAR(1000),
    file_name VARCHAR(255) NOT NULL,
    file_path VARCHAR(255) NOT NULL,
    file_size BIGINT,
    operator_id BIGINT,
    remark VARCHAR(1000),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_supplementary_event_time (operation_event_id, sampled_at),
    INDEX idx_supplementary_station_time (station_id, sampled_at),
    INDEX idx_supplementary_review (review_status, created_at)
);

-- 设备计量检定、校准、验收和量值溯源证书档案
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

-- 监测数据与运行记录备份、摘要校验和恢复验证台账
CREATE TABLE IF NOT EXISTS data_backup_record (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    station_id BIGINT NOT NULL,
    backup_type VARCHAR(30) NOT NULL,
    period_start DATE NOT NULL,
    period_end DATE NOT NULL,
    backup_set_name VARCHAR(200),
    storage_location VARCHAR(500),
    file_size_bytes BIGINT,
    checksum_algorithm VARCHAR(20),
    checksum_value VARCHAR(160),
    started_at DATETIME NOT NULL,
    completed_at DATETIME NOT NULL,
    status VARCHAR(20) NOT NULL,
    failure_reason VARCHAR(1000),
    verification_status VARCHAR(20) NOT NULL DEFAULT 'pending',
    verification_method VARCHAR(30),
    restored_item_count BIGINT,
    verified_at DATETIME,
    verifier_id BIGINT,
    verification_remark VARCHAR(1000),
    operator_id BIGINT,
    remark VARCHAR(1000),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_backup_station_period (station_id, period_start, period_end),
    INDEX idx_backup_status_verification (status, verification_status),
    INDEX idx_backup_completed (completed_at)
);

-- 废液当前结存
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

-- 废液收集与转运流水，quantity 为库存变化量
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
