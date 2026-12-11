package com.ruoyi.system.service;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.system.domain.FireAccessQuery;
public class FireWorkflowIntegrationTest {
 static void check(boolean v,String message){if(!v)throw new AssertionError(message);}
 static void denied(Runnable r){try{r.run();throw new AssertionError("Expected service rejection");}catch(ServiceException expected){}}
 static void user(Set<String> permissions){SysUser user=new SysUser();user.setUserId(990001L);user.setUserName("workflow-test");LoginUser login=new LoginUser(990001L,1L,user,permissions);SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,null,login.getAuthorities()));}
 static void admin(){user(Set.of("*:*:*"));var login=com.ruoyi.common.utils.SecurityUtils.getLoginUser();login.setUserId(1L);login.getUser().setUserId(1L);}
 static Map<String,Object> command(String action,int version,String request){return new HashMap<>(Map.of("action",action,"version",version,"requestId",request,"note","integration test","category","ordinary"));}
 public static void main(String[] args){
 DriverManagerDataSource ds=new DriverManagerDataSource(System.getProperty("workflow.test.url",System.getenv("WORKFLOW_TEST_URL")),System.getProperty("workflow.test.user",System.getenv("WORKFLOW_TEST_USER")),System.getProperty("workflow.test.password",System.getenv("WORKFLOW_TEST_PASSWORD")));JdbcTemplate db=new JdbcTemplate(ds);String id="workflow-test-"+UUID.randomUUID();boolean[] visible={true};
 FireAlarmQueryService scoped=new FireAlarmQueryService(null,null){@Override public List<Map<String,Object>> alarms(FireAccessQuery q){return visible[0]&&id.equals(q.getId())?List.of(new HashMap<>(Map.of("id",id))):List.of();}};
 FireWorkflowStore store=new FireWorkflowStore(db);FireAlarmWorkflowService service=new FireAlarmWorkflowService(store,scoped);
 try{new TransactionTemplate(new DataSourceTransactionManager(ds)).execute(status->{status.setRollbackOnly();admin();
 var submit=command("submit",0,"first");check(((Number)service.act(id,submit).get("version")).intValue()==1,"submit version");service.act(id,submit);check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_workflow_history WHERE alarm_id=?",Integer.class,id)==1,"idempotency history");
 denied(()->service.act(id,command("close",0,"stale")));denied(()->service.act(id,command("close",1,"first")));
 user(Set.of("*:*:*"));var staffRole=new com.ruoyi.common.core.domain.entity.SysRole();staffRole.setRoleKey("fire_staff");com.ruoyi.common.utils.SecurityUtils.getLoginUser().getUser().setRoles(List.of(staffRole));
 check(((List<?>)service.get(id).get("allowedActions")).isEmpty(),"staff must have no approval buttons even with wildcard");
 denied(()->service.act(id,command("close",1,"staff-wildcard")));
 user(Set.of("fire:workflow:intake"));com.ruoyi.common.utils.SecurityUtils.getLoginUser().setUserId(990002L);com.ruoyi.common.utils.SecurityUtils.getLoginUser().getUser().setUserId(990002L);check(((List<?>)service.get(id).get("history")).size()==1,"second user sees shared history");denied(()->service.act(id,command("close",1,"unauthorized")));
 visible[0]=false;denied(()->service.get(id));denied(()->service.act(id,submit));visible[0]=true;
 admin();check("closed".equals(service.act(id,command("close",1,"approve")).get("state")),"ordinary route");
 check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_workflow_history WHERE alarm_id=?",Integer.class,id)==2,"rejected writes changed history");return null;});
 check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_workflow WHERE alarm_id=?",Integer.class,id)==0,"rollback state cleanup");check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_workflow_history WHERE alarm_id=?",Integer.class,id)==0,"rollback history cleanup");new TransactionTemplate(new DataSourceTransactionManager(ds)).execute(status->{status.setRollbackOnly();user(Set.of("fire:workflow:intake"));var role=new com.ruoyi.common.core.domain.entity.SysRole();role.setRoleKey("fire_staff");com.ruoyi.common.utils.SecurityUtils.getLoginUser().getUser().setRoles(List.of(role));
 check("closure_review".equals(service.act(id,command("submit",0,"staff-submit")).get("state")),"staff submit");
 denied(()->service.act(id,command("close",1,"staff-close")));
 admin();check("intake".equals(service.act(id,command("reject",1,"return")).get("state")),"admin return");
 user(Set.of("fire:workflow:intake"));service.act(id,command("submit",2,"resubmit"));admin();check("closed".equals(service.act(id,command("close",3,"finish")).get("state")),"staff resubmit then admin close");
 check(((List<?>)service.get(id).get("history")).size()==4,"complete shared history");return null;});
 System.out.println("PASS workflow JDBC transaction: idempotency, stale/conflicting request, stage permissions, scope gate, ordinary route, rollback cleanup");
 }finally{SecurityContextHolder.clearContext();}
 }
}
