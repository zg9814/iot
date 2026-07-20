USE yunwei_platform_v3;

-- HJ 817/HJ 818 空气站和 HJ 915.3 水站结构化巡检结果。
ALTER TABLE task_execution
    ADD COLUMN checklist_code VARCHAR(80) AFTER next_action,
    ADD COLUMN checklist_name VARCHAR(160) AFTER checklist_code,
    ADD COLUMN checklist_data LONGTEXT AFTER checklist_name,
    ADD COLUMN checklist_total_count INT AFTER checklist_data,
    ADD COLUMN checklist_abnormal_count INT AFTER checklist_total_count,
    ADD COLUMN checklist_unresolved_count INT AFTER checklist_abnormal_count;
