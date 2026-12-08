-- Run before deploying the new backend. Back up fire_119_incident first.
-- Apply the ALTER once; existing place_id values are retained.
ALTER TABLE fire_119_incident
 ADD COLUMN place_match_method varchar(16) NULL,
 ADD COLUMN place_match_basis varchar(1000) NULL,
 ADD COLUMN place_checked_by bigint NULL,
 ADD COLUMN place_checked_at datetime NULL;
CREATE TABLE IF NOT EXISTS fire_alarm_place_link (
 alarm_id varchar(128) NOT NULL PRIMARY KEY, place_id bigint NOT NULL,
 operator_id bigint NOT NULL, updated_at datetime NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS fire_alarm_place_history (
 id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY, alarm_id varchar(128) NOT NULL,
 place_id bigint NOT NULL, operator_id bigint NOT NULL, created_at datetime NOT NULL,
 KEY idx_alarm_time(alarm_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
