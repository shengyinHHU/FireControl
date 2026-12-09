-- Apply AFTER fire_alarm_sms_settings.sql, BEFORE deploying the variable-recipient backend.
-- Repeat-safe upgrade: preserve the saved two numbers, and never reset a saved list (including []).
SET NAMES utf8mb4;
USE dachang;
SET @recipients_upgrade = IF(
 (SELECT COUNT(*) FROM information_schema.columns
  WHERE table_schema=DATABASE() AND table_name='fire_alarm_sms_settings' AND column_name='recipients')=0,
 'ALTER TABLE fire_alarm_sms_settings ADD COLUMN recipients JSON NULL COMMENT ''有序接收号码列表；空数组暂停新通知''',
 'SELECT 1');
PREPARE recipients_stmt FROM @recipients_upgrade;
EXECUTE recipients_stmt;
DEALLOCATE PREPARE recipients_stmt;
UPDATE fire_alarm_sms_settings
SET recipients=CASE
 WHEN TRIM(mobile1)='' AND TRIM(mobile2)='' THEN JSON_ARRAY()
 WHEN TRIM(mobile1)='' THEN JSON_ARRAY(TRIM(mobile2))
 WHEN TRIM(mobile2)='' OR TRIM(mobile1)=TRIM(mobile2) THEN JSON_ARRAY(TRIM(mobile1))
 ELSE JSON_ARRAY(TRIM(mobile1),TRIM(mobile2)) END
WHERE recipients IS NULL;
