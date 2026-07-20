USE yunwei_platform_v3;

ALTER TABLE device_data_rtd
    ADD COLUMN sample_count INT AFTER data_time,
    ADD COLUMN window_start DATETIME AFTER sample_count,
    ADD COLUMN window_end DATETIME AFTER window_start,
    ADD COLUMN calculation_basis VARCHAR(160) AFTER window_end;

UPDATE monitoring_standard_rule
SET remark = '1小时平均'
WHERE profile_code = 'ambient_air_gb3095_2026_ii_transition'
  AND factor_code = 'a21007'
  AND data_type = 'hourly'
  AND stat_type = 'Avg'
  AND alarm_type = 'upper';

INSERT INTO monitoring_standard_rule
(profile_code, profile_name, monitoring_mode, standard_code, standard_level,
 factor_code, data_type, stat_type, alarm_type, threshold, unit,
 effective_from, effective_to, enabled, remark)
VALUES
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a21007', 'rolling_8h', 'Avg',
 'upper', 0.16, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 '日最大8小时平均二级限值；每窗口至少6个有效小时值'),
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a05024', 'rolling_8h', 'Avg',
 'upper', 0.16, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 '兼容设备臭氧编码；每窗口至少6个有效小时值'),
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a21026', 'daily_eval', 'Avg',
 'upper', 0.05, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 '自动日评价；至少20个有效小时值'),
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a21004', 'daily_eval', 'Avg',
 'upper', 0.05, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 '自动日评价；至少20个有效小时值'),
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a21005', 'daily_eval', 'Avg',
 'upper', 4.0, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 '自动日评价；至少20个有效小时值'),
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a34002', 'daily_eval', 'Avg',
 'upper', 0.12, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 '自动日评价；至少20个有效小时值；过渡限值'),
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a34004', 'daily_eval', 'Avg',
 'upper', 0.06, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 '自动日评价；至少20个有效小时值；过渡限值'),
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a21007', 'daily_eval', 'Max8h',
 'upper', 0.16, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 'O3日最大8小时平均；通常至少14个有效窗口'),
('ambient_air_gb3095_2026_ii_transition', '环境空气二级（2026-2030过渡）',
 'ambient_air', 'GB 3095-2026', '二级', 'a05024', 'daily_eval', 'Max8h',
 'upper', 0.16, 'mg/m³', '2026-03-01', '2030-12-31', 1,
 '兼容设备臭氧编码；通常至少14个有效窗口')
ON DUPLICATE KEY UPDATE
    threshold = VALUES(threshold),
    unit = VALUES(unit),
    effective_from = VALUES(effective_from),
    effective_to = VALUES(effective_to),
    enabled = VALUES(enabled),
    remark = VALUES(remark);
