-- Apply once to the existing yunwei_platform_v3 database.
ALTER TABLE device_data_rtd
    ADD INDEX idx_device_type_time (device_id, data_type, data_time);

ALTER TABLE task
    ADD INDEX idx_task_created (created_at),
    ADD INDEX idx_task_assignee_created (assignee_id, created_at),
    ADD INDEX idx_task_parent_created (parent_id, created_at),
    ADD INDEX idx_task_scheduler (type, status, next_execute_at);

ALTER TABLE task_approval
    ADD INDEX idx_task_approval_task_created (task_id, created_at);

ALTER TABLE task_execution
    ADD INDEX idx_task_execution_task_created (task_id, created_at);

ALTER TABLE task_attachment
    ADD INDEX idx_task_attachment_task_created (task_id, created_at);
