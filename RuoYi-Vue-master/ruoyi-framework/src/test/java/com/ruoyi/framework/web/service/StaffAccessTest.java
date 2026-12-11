package com.ruoyi.framework.web.service;
import java.util.*;import java.lang.reflect.*;
import com.ruoyi.common.core.domain.entity.*;import com.ruoyi.common.core.domain.model.LoginUser;import com.ruoyi.common.utils.*;
import com.ruoyi.system.service.*;import com.ruoyi.system.fire.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;import org.springframework.security.core.context.SecurityContextHolder;
public class StaffAccessTest {
 static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static SysMenu menu(String permission){var m=new SysMenu();m.setStatus("0");m.setPerms(permission);return m;}
 public static void main(String[] args)throws Exception{
  var attrs=new HashMap<String,Object>(); org.springframework.web.context.request.RequestContextHolder.setRequestAttributes((org.springframework.web.context.request.RequestAttributes)Proxy.newProxyInstance(org.springframework.web.context.request.RequestAttributes.class.getClassLoader(),new Class[]{org.springframework.web.context.request.RequestAttributes.class},(proxy,method,values)->{ if(method.getName().equals("setAttribute")){attrs.put((String)values[0],values[1]);return null;} if(method.getName().equals("getAttribute"))return attrs.get(values[0]);return null;}));
  var role=new SysRole();role.setRoleId(900L);role.setRoleKey("fire_staff");role.setStatus("0");role.setDataScope("2");
  var user=new SysUser();user.setUserId(900L);user.setUserName("dc_staff");user.setRoles(List.of(role));
  var normal=List.of("fire:places:list","fire:gateways:list","fire:video:list","fire:sms:send","system:user:edit","system:role:edit","fire:workflow:intake");
  var menus=new ArrayList<SysMenu>();normal.forEach(p->menus.add(menu(p)));menus.add(menu("fire:workflow:close"));menus.add(menu("fire:workflow:dutyReview"));menus.add(menu("*:*:*"));
  var ms=(ISysMenuService)Proxy.newProxyInstance(ISysMenuService.class.getClassLoader(),new Class[]{ISysMenuService.class},(p,m,a)->m.getName().equals("selectMenuList")?menus:Set.of());
  var service=new SysPermissionService();var field=SysPermissionService.class.getDeclaredField("menuService");field.setAccessible(true);field.set(service,ms);
  var permissions=service.getMenuPermission(user);normal.forEach(p->check(permissions.contains(p),"missing "+p));
  check(!permissions.contains("fire:workflow:close")&&!permissions.contains("*:*:*"),"approval not granted");check("1".equals(role.getDataScope()),"full scope");check(role.getPermissions().contains("fire:places:list"),"scope permissions");
  var login=new LoginUser(900L,103L,user,new HashSet<>(permissions));SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,null,login.getAuthorities()));
  new FireVideoClient(new FireVideoProperties(),null,null).requireAccess();var guard=new PermissionService();check(guard.hasPermi("fire:video:list"),"video allowed");
  login.setPermissions(Set.of("*:*:*"));check(!guard.hasPermi("fire:workflow:close"),"wildcard approval denied");check(!guard.hasAnyPermi("fire:workflow:dutyReview,fire:workflow:close"),"any approval denied");check(!SecurityUtils.hasPermi("fire:workflow:close"),"service approval denied");check(!new FireWorkflowStore(null).pending("closure_review"),"workflow approval denied");
  user.setRoles(List.of());try{new FireVideoClient(new FireVideoProperties(),null,null).requireAccess();throw new AssertionError("unrelated user granted video");}catch(com.ruoyi.common.exception.ServiceException expected){}
  user.setUserId(1L);login.setUserId(1L);check(guard.hasPermi("fire:workflow:close"),"admin approval retained");new FireVideoClient(new FireVideoProperties(),null,null).requireAccess();
  SecurityContextHolder.clearContext();System.out.println("PASS staff non-approval permissions, video access, full scope, wildcard approval denial, admin approval, unrelated user restrictions");
 }
}
