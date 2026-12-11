package com.ruoyi.common.utils;
import java.util.Set;
import com.ruoyi.common.core.domain.entity.SysUser;
/** 普通员工开放非审批功能；审批能力不能由其他角色叠加获得。 */
public final class StaffPermissionPolicy {
 private StaffPermissionPolicy() {}
 public static boolean isStaff(SysUser user) {
  return user!=null && !user.isAdmin() && user.getRoles()!=null && user.getRoles().stream().anyMatch(r->"fire_staff".equals(r.getRoleKey()) && !"1".equals(r.getStatus()));
 }
 public static boolean isApproval(String permission) {
  return Set.of("fire:workflow:close","fire:workflow:dutyReview","fire:workflow:teamReview","fire:workflow:chiefSign").contains(permission==null?"":permission.trim());
 }
}
