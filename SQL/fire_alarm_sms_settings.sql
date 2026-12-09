-- Apply after fire_sms.sql and fire_alarm_sms.sql, BEFORE deploying the new backend.
-- Additive/repeat-safe; does not send messages or enqueue historical alarms.
SET NAMES utf8mb4;
USE dachang;
CREATE TABLE IF NOT EXISTS fire_alarm_sms_settings (
 rule_id VARCHAR(32) NOT NULL PRIMARY KEY,
 mobile1 VARCHAR(16) NOT NULL,
 mobile2 VARCHAR(16) NOT NULL,
 revision BIGINT NOT NULL DEFAULT 1,
 updated_by VARCHAR(64) NOT NULL DEFAULT 'migration',
 updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='全局火情短信接收号码配置';
INSERT IGNORE INTO fire_alarm_sms_settings(rule_id,mobile1,mobile2)
VALUES('dachang-fire-v1','14751961702','18118819985');
-- Freeze recipients per alarm, including tasks created by the previous backend.
CREATE TABLE IF NOT EXISTS fire_alarm_sms_dispatch (
 alarm_id VARCHAR(160) NOT NULL PRIMARY KEY,
 config_revision BIGINT NOT NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
INSERT IGNORE INTO fire_alarm_sms_dispatch(alarm_id,config_revision)
SELECT DISTINCT alarm_id,0 FROM fire_alarm_sms_task;
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
SELECT '火情短信·配置',COALESCE((SELECT menu_id FROM sys_menu WHERE perms='fire:alarms:list' ORDER BY menu_id LIMIT 1),0),98,'#',1,1,'F','1','0','fire:alarms:sms','#','admin',NOW()
WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:alarms:sms');
