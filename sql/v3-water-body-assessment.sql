USE yunwei_platform_v3;

ALTER TABLE device
    ADD COLUMN water_body_type VARCHAR(30) AFTER monitoring_mode;

UPDATE device
SET water_body_type = 'river'
WHERE monitoring_mode = 'surface_water'
  AND (water_body_type IS NULL OR water_body_type = '');

INSERT IGNORE INTO monitoring_standard_profile
(code, name, monitoring_mode, standard_code, standard_level, description, enabled) VALUES
('surface_water_lake_reservoir_i', '地表水湖库 I 类', 'surface_water', 'GB 3838-2002', 'I类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('surface_water_lake_reservoir_ii', '地表水湖库 II 类', 'surface_water', 'GB 3838-2002', 'II类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('surface_water_lake_reservoir_iii', '地表水湖库 III 类', 'surface_water', 'GB 3838-2002', 'III类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('surface_water_lake_reservoir_iv', '地表水湖库 IV 类', 'surface_water', 'GB 3838-2002', 'IV类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1),
('surface_water_lake_reservoir_v', '地表水湖库 V 类', 'surface_water', 'GB 3838-2002', 'V类', '湖泊、非河流型水库标准；总磷采用湖库限值，并单独评价营养状态。', 1);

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

INSERT IGNORE INTO factor
(code, name, unit, alarm_upper, alarm_lower, device_type, sort_order) VALUES
('w01016', '叶绿素a', 'mg/L', NULL, NULL, 'water', 12),
('water_sd', '透明度（扩展采集项）', 'm', NULL, NULL, 'water', 13);
