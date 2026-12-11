-- Staff role: all enabled non-approval functions, full data scope.
SET @staff_role=(SELECT role_id FROM sys_role WHERE role_key='fire_staff' AND del_flag='0' LIMIT 1);
UPDATE sys_role SET data_scope='1',remark='所有非审批功能；禁止警情审批',update_time=NOW() WHERE role_id=@staff_role;
DELETE FROM sys_role_menu WHERE role_id=@staff_role;
INSERT INTO sys_role_menu(role_id,menu_id)
SELECT @staff_role,menu_id FROM sys_menu WHERE @staff_role IS NOT NULL AND status='0'
AND COALESCE(perms,'') NOT IN ('fire:workflow:close','fire:workflow:dutyReview','fire:workflow:teamReview','fire:workflow:chiefSign','*:*:*');
