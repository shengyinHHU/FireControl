-- Only register the maintenance permission. Runtime control is stored in Redis, outside MySQL restores.
SET NAMES utf8mb4;
USE dachang;
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time)
SELECT '大屏报警·数据库维护',COALESCE((SELECT m.menu_id FROM (SELECT menu_id FROM sys_menu WHERE perms='fire:alarms:list' ORDER BY menu_id LIMIT 1) m),0),99,'#',1,1,'F','1','0','fire:alarms:maintenance','#','admin',NOW()
WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:alarms:maintenance');
