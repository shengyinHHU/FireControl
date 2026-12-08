-- Run after fire_sms.sql. Additive, repeat-safe; does not send SMS or change historical alarms.
SET NAMES utf8mb4;
USE dachang;
CREATE TABLE IF NOT EXISTS fire_alarm_sms_control (
 rule_id VARCHAR(32) NOT NULL PRIMARY KEY,
 activated_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
-- Baseline is established on the first enabled worker run, not on every restart.
CREATE TABLE IF NOT EXISTS fire_alarm_sms_task (
 task_id CHAR(36) NOT NULL PRIMARY KEY,
 alarm_id VARCHAR(160) NOT NULL,
 recipient_name VARCHAR(100) NOT NULL,
 mobile VARCHAR(16) NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'queued',
 claimed_at DATETIME(6) NULL,
 created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 UNIQUE KEY uk_alarm_sms_recipient(alarm_id,mobile),
 KEY idx_alarm_sms_pending(status,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='大厂街道火警固定收件人通知队列；task_id对应fire_sms_record.request_id且sender_user_id=0';
