USE yunwei_platform_v3;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.columns
     WHERE table_schema = DATABASE() AND table_name = 'station_member' AND column_name = 'is_primary') = 0,
    'ALTER TABLE station_member ADD COLUMN is_primary TINYINT(1) NOT NULL DEFAULT 0 AFTER member_id',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS device_member (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_id BIGINT NOT NULL,
    member_id BIGINT NOT NULL,
    is_primary TINYINT(1) NOT NULL DEFAULT 0,
    UNIQUE KEY uk_device_member (device_id, member_id),
    INDEX idx_device_member_member (member_id, device_id)
);

-- 仅移除完全重复的关联；成员和责任范围本身不删除。
DELETE duplicate_link
FROM station_member duplicate_link
JOIN station_member keep_link
  ON keep_link.station_id = duplicate_link.station_id
 AND keep_link.member_id = duplicate_link.member_id
 AND keep_link.id < duplicate_link.id;

-- 历史站点只有一名负责人时，可安全地将其设为主要负责人。
UPDATE station_member sm
JOIN (
    SELECT station_id, MIN(id) AS only_id
    FROM station_member
    GROUP BY station_id
    HAVING COUNT(*) = 1
) single_owner ON single_owner.only_id = sm.id
SET sm.is_primary = 1;

-- 一个登录账号只对应一份人员档案；重复档案保留但解除重复账号绑定。
UPDATE member duplicate_member
JOIN (
    SELECT user_id, MIN(id) AS keep_id
    FROM member
    WHERE user_id IS NOT NULL
    GROUP BY user_id
    HAVING COUNT(*) > 1
) duplicate_user ON duplicate_user.user_id = duplicate_member.user_id
SET duplicate_member.user_id = NULL
WHERE duplicate_member.id <> duplicate_user.keep_id;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'member' AND index_name = 'uk_member_user') = 0,
    'CREATE UNIQUE INDEX uk_member_user ON member (user_id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'station_member' AND index_name = 'uk_station_member') = 0,
    'CREATE UNIQUE INDEX uk_station_member ON station_member (station_id, member_id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @sql = IF(
    (SELECT COUNT(*) FROM information_schema.statistics
     WHERE table_schema = DATABASE() AND table_name = 'station_member' AND index_name = 'idx_station_member_member') = 0,
    'CREATE INDEX idx_station_member_member ON station_member (member_id, station_id)',
    'SELECT 1'
);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
