-- Local workflow only; does not alter external incident status. Run before deploying application.
CREATE TABLE IF NOT EXISTS fire_alarm_workflow (
 alarm_id varchar(128) COLLATE utf8mb4_bin PRIMARY KEY,
 state varchar(32) NOT NULL DEFAULT 'intake', category varchar(32) NOT NULL DEFAULT '',
 version bigint NOT NULL DEFAULT 0, INDEX idx_workflow_state(state)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS fire_alarm_workflow_history (
 id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
 alarm_id varchar(128) COLLATE utf8mb4_bin NOT NULL, request_id varchar(100) COLLATE utf8mb4_bin NOT NULL,
 action varchar(32) NOT NULL, note varchar(2000) NOT NULL, operator_id bigint NOT NULL,
 operator varchar(100) NOT NULL, from_state varchar(32) NOT NULL, to_state varchar(32) NOT NULL,
 request_category varchar(32) NOT NULL DEFAULT '', expected_version bigint NOT NULL,
 created_at datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
 UNIQUE KEY uk_workflow_request(alarm_id,request_id), INDEX idx_workflow_history(alarm_id,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
SET @workflow_parent=(SELECT menu_id FROM sys_menu WHERE perms='fire:alarms:list' ORDER BY menu_id LIMIT 1);
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time)
SELECT '值班受理',@workflow_parent,1,'#','F','0','0','fire:workflow:intake','admin',NOW()
WHERE @workflow_parent IS NOT NULL AND NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:workflow:intake');
INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,menu_check_strictly,dept_check_strictly,status,del_flag,create_by,create_time)
SELECT '值班受理','fire_workflow_intake',20,'2',1,1,'0','0','admin',NOW()
WHERE NOT EXISTS(SELECT 1 FROM sys_role WHERE role_key='fire_workflow_intake');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r JOIN sys_menu m ON m.perms IN ('fire:workflow:intake','fire:alarms:list') OR m.menu_id=@workflow_parent
WHERE r.role_key='fire_workflow_intake' AND NOT EXISTS(SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=r.role_id AND rm.menu_id=m.menu_id);
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time)
SELECT '值班领导审核',@workflow_parent,2,'#','F','0','0','fire:workflow:dutyReview','admin',NOW()
WHERE @workflow_parent IS NOT NULL AND NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:workflow:dutyReview');
INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,menu_check_strictly,dept_check_strictly,status,del_flag,create_by,create_time)
SELECT '值班领导审核','fire_workflow_dutyReview',21,'2',1,1,'0','0','admin',NOW()
WHERE NOT EXISTS(SELECT 1 FROM sys_role WHERE role_key='fire_workflow_dutyReview');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r JOIN sys_menu m ON m.perms IN ('fire:workflow:dutyReview','fire:alarms:list') OR m.menu_id=@workflow_parent
WHERE r.role_key='fire_workflow_dutyReview' AND NOT EXISTS(SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=r.role_id AND rm.menu_id=m.menu_id);
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time)
SELECT '站带队领导审核',@workflow_parent,3,'#','F','0','0','fire:workflow:teamReview','admin',NOW()
WHERE @workflow_parent IS NOT NULL AND NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:workflow:teamReview');
INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,menu_check_strictly,dept_check_strictly,status,del_flag,create_by,create_time)
SELECT '站带队领导审核','fire_workflow_teamReview',22,'2',1,1,'0','0','admin',NOW()
WHERE NOT EXISTS(SELECT 1 FROM sys_role WHERE role_key='fire_workflow_teamReview');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r JOIN sys_menu m ON m.perms IN ('fire:workflow:teamReview','fire:alarms:list') OR m.menu_id=@workflow_parent
WHERE r.role_key='fire_workflow_teamReview' AND NOT EXISTS(SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=r.role_id AND rm.menu_id=m.menu_id);
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time)
SELECT '主要领导签批',@workflow_parent,4,'#','F','0','0','fire:workflow:chiefSign','admin',NOW()
WHERE @workflow_parent IS NOT NULL AND NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:workflow:chiefSign');
INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,menu_check_strictly,dept_check_strictly,status,del_flag,create_by,create_time)
SELECT '主要领导签批','fire_workflow_chiefSign',23,'2',1,1,'0','0','admin',NOW()
WHERE NOT EXISTS(SELECT 1 FROM sys_role WHERE role_key='fire_workflow_chiefSign');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r JOIN sys_menu m ON m.perms IN ('fire:workflow:chiefSign','fire:alarms:list') OR m.menu_id=@workflow_parent
WHERE r.role_key='fire_workflow_chiefSign' AND NOT EXISTS(SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=r.role_id AND rm.menu_id=m.menu_id);
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time)
SELECT '跟踪办理',@workflow_parent,5,'#','F','0','0','fire:workflow:track','admin',NOW()
WHERE @workflow_parent IS NOT NULL AND NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:workflow:track');
INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,menu_check_strictly,dept_check_strictly,status,del_flag,create_by,create_time)
SELECT '跟踪办理','fire_workflow_track',24,'2',1,1,'0','0','admin',NOW()
WHERE NOT EXISTS(SELECT 1 FROM sys_role WHERE role_key='fire_workflow_track');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r JOIN sys_menu m ON m.perms IN ('fire:workflow:track','fire:alarms:list') OR m.menu_id=@workflow_parent
WHERE r.role_key='fire_workflow_track' AND NOT EXISTS(SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=r.role_id AND rm.menu_id=m.menu_id);
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,menu_type,visible,status,perms,create_by,create_time)
SELECT '闭环审核',@workflow_parent,6,'#','F','0','0','fire:workflow:close','admin',NOW()
WHERE @workflow_parent IS NOT NULL AND NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:workflow:close');
INSERT INTO sys_role(role_name,role_key,role_sort,data_scope,menu_check_strictly,dept_check_strictly,status,del_flag,create_by,create_time)
SELECT '闭环审核','fire_workflow_close',25,'2',1,1,'0','0','admin',NOW()
WHERE NOT EXISTS(SELECT 1 FROM sys_role WHERE role_key='fire_workflow_close');
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT r.role_id,m.menu_id FROM sys_role r JOIN sys_menu m ON m.perms IN ('fire:workflow:close','fire:alarms:list') OR m.menu_id=@workflow_parent
WHERE r.role_key='fire_workflow_close' AND NOT EXISTS(SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=r.role_id AND rm.menu_id=m.menu_id);
-- Roles use custom data scope: configure permitted departments and explicitly assign users before use. No existing user assignments are changed.

-- Grant menu ancestors for navigation, without granting sibling action permissions.
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT DISTINCT r.role_id,a.menu_id FROM sys_role r
JOIN sys_menu leaf ON leaf.perms='fire:alarms:list'
LEFT JOIN sys_menu p1 ON p1.menu_id=leaf.parent_id
LEFT JOIN sys_menu p2 ON p2.menu_id=p1.parent_id
LEFT JOIN sys_menu p3 ON p3.menu_id=p2.parent_id
JOIN sys_menu a ON a.menu_id IN(p1.menu_id,p2.menu_id,p3.menu_id)
WHERE r.role_key IN('fire_workflow_intake','fire_workflow_dutyReview','fire_workflow_teamReview','fire_workflow_chiefSign','fire_workflow_track','fire_workflow_close')
AND NOT EXISTS(SELECT 1 FROM sys_role_menu rm WHERE rm.role_id=r.role_id AND rm.menu_id=a.menu_id);
