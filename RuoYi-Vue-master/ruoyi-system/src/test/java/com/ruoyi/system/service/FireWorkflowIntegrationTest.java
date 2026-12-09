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
 static Map<String,Object> command(String action,int version,String request){return new HashMap<>(Map.of("action",action,"version",version,"requestId",request,"note","integration test","category","ordinary"));}
 public static void main(String[] args){
 DriverManagerDataSource ds=new DriverManagerDataSource(System.getenv("WORKFLOW_TEST_URL"),System.getenv("WORKFLOW_TEST_USER"),System.getenv("WORKFLOW_TEST_PASSWORD"));JdbcTemplate db=new JdbcTemplate(ds);String id="workflow-test-"+UUID.randomUUID();boolean[] visible={true};
 FireAlarmQueryService scoped=new FireAlarmQueryService(null,null){@Override public List<Map<String,Object>> alarms(FireAccessQuery q){return visible[0]&&id.equals(q.getId())?List.of(new HashMap<>(Map.of("id",id))):List.of();}};
 FireWorkflowStore store=new FireWorkflowStore(db);FireAlarmWorkflowService service=new FireAlarmWorkflowService(store,scoped);
 try{new TransactionTemplate(new DataSourceTransactionManager(ds)).execute(status->{status.setRollbackOnly();user(Set.of("fire:workflow:intake","fire:workflow:dutyReview"));
 var submit=command("submit",0,"first");check(((Number)service.act(id,submit).get("version")).intValue()==1,"submit version");service.act(id,submit);check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_workflow_history WHERE alarm_id=?",Integer.class,id)==1,"idempotency history");
 denied(()->service.act(id,command("approve",0,"stale")));denied(()->service.act(id,command("approve",1,"first")));
 user(Set.of("fire:workflow:intake"));denied(()->service.act(id,command("approve",1,"unauthorized")));
 visible[0]=false;denied(()->service.get(id));denied(()->service.act(id,submit));visible[0]=true;
 user(Set.of("fire:workflow:dutyReview"));check("reporting".equals(service.act(id,command("approve",1,"approve")).get("state")),"ordinary route");
 check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_workflow_history WHERE alarm_id=?",Integer.class,id)==2,"rejected writes changed history");return null;});
 check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_workflow WHERE alarm_id=?",Integer.class,id)==0,"rollback state cleanup");check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_workflow_history WHERE alarm_id=?",Integer.class,id)==0,"rollback history cleanup");System.out.println("PASS workflow JDBC transaction: idempotency, stale/conflicting request, stage permissions, scope gate, ordinary route, rollback cleanup");
 }finally{SecurityContextHolder.clearContext();}
 }
}
