-- Apply once to the existing yunwei_platform_v3 database.
ALTER TABLE device_data
    ADD INDEX idx_device_type_time (device_id, data_type, data_time);

ALTER TABLE device_data_rtd
    ADD INDEX idx_data_id (data_id);
