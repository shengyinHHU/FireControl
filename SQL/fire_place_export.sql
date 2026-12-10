-- Add export permission only; existing business data and role grants remain unchanged. Repeat-safe.
SET NAMES utf8mb4;
USE dachang;
INSERT INTO sys_menu(menu_name,parent_id,order_num,path,component,is_frame,is_cache,menu_type,visible,status,perms,icon,create_by,create_time,remark)
SELECT '重点场所导出',COALESCE((SELECT m.menu_id FROM (SELECT menu_id FROM sys_menu WHERE perms='fire:places:list' ORDER BY menu_id LIMIT 1) m),0),99,'','',1,0,'F','1','0','fire:places:export','#','admin',NOW(),'导出全部可查看的重点场所，沿用列表数据范围'
WHERE NOT EXISTS(SELECT 1 FROM sys_menu WHERE perms='fire:places:export');
