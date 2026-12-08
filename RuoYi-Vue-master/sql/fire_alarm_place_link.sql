-- Execute once before starting the updated backend. Existing incidents are unchanged.
CREATE TABLE IF NOT EXISTS fire_alarm_place_link (
 alarm_id varchar(128) NOT NULL PRIMARY KEY,
 place_id bigint NOT NULL,
 operator_id bigint NOT NULL,
 updated_at datetime NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS fire_alarm_place_history (
 id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
 alarm_id varchar(128) NOT NULL,
 place_id bigint NOT NULL,
 operator_id bigint NOT NULL,
 created_at datetime NOT NULL,
 KEY idx_alarm_time(alarm_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
