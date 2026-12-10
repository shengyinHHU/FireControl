import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;
import com.github.pagehelper.PageHelper;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.fire.*;
import com.ruoyi.system.domain.FireAccessQuery;
import com.ruoyi.system.service.*;
import com.ruoyi.web.controller.fire.FireAlarmMaintenanceController;

/** Real isolated Redis and Lua CAS; no SQL connection or business state. */
class MaintenanceIntegrationCheck {
 static int checks;
 static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);checks++;}
 static class Queries extends FireAlarmQueryService {
  int calls;Runnable during=()->{};RuntimeException failure;
  Queries(){super(null,new Fire119Properties());}
  @Override public List<Map<String,Object>> alarms(FireAccessQuery q){calls++;check(q.getWorkflowStatus().equals("open"),"dashboard only open workflow");check(PageHelper.getLocalPage().getPageSize()==1000,"bounded dashboard query");during.run();if(failure!=null)throw failure;return List.of(Map.of("id","119:fixture"));}
 }
 public static class Permissions {Set<String> allowed=Set.of();public boolean hasPermi(String value){return allowed.contains(value);}}
 @Configuration @EnableMethodSecurity static class Security { }
 public static void main(String[] args)throws Exception {
  var factory=new LettuceConnectionFactory("127.0.0.1",Integer.parseInt(args[0]));factory.afterPropertiesSet();factory.start();
  var redis=new StringRedisTemplate(factory);redis.afterPropertiesSet();
  var updates=new FireAlarmUpdates();
  try {
   var first=new FireAlarmMaintenance(redis,updates);var second=new FireAlarmMaintenance(redis,updates);
   var initial=first.read();check(!initial.paused()&&initial.revision().equals(second.read().revision()),"all backend instances share initial revision");
   check(redis.getExpire(FireAlarmMaintenance.KEY)==-1L,"maintenance state never auto-expires");
   var hints=new AtomicInteger();var subscription=updates.subscribe(20,Set.of(),new FireAlarmUpdates.Sink(){public void send(String event){if(event.equals("alarm-change"))hints.incrementAndGet();}public void close(){}});
   var paused=first.save(new FireAlarmMaintenance.Update(true,initial.revision()),"operator");
   check(second.read().paused()&&second.read().revision().equals(paused.revision()),"global pause shared across instances independent of SQL");
   long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);while(hints.get()==0&&System.nanoTime()<deadline)Thread.sleep(10);
   check(hints.get()>0,"maintenance broadcasts to streams even without visible gateways");subscription.run();
   try{second.save(new FireAlarmMaintenance.Update(false,initial.revision()),"stale");throw new AssertionError("stale state accepted");}catch(ServiceException expected){checks++;}
   var queries=new Queries();var dashboard=new FireAlarmDashboardService(queries,first);
   check(Boolean.FALSE.equals(dashboard.snapshot().get("available"))&&queries.calls==0,"paused snapshot does not touch SQL during restore");
   var restarted=new FireAlarmMaintenance(redis,updates);check(restarted.read().paused(),"backend recreation preserves pause");
   var resumed=second.save(new FireAlarmMaintenance.Update(false,paused.revision()),"operator");
   check(!resumed.paused()&&!resumed.revision().equals(initial.revision()),"resume creates persistent generation for offline screens");
   check(Boolean.TRUE.equals(dashboard.snapshot().get("available"))&&queries.calls==1,"active snapshot returns scoped query");check(PageHelper.getLocalPage()==null,"pagination cleared after success");
   queries.during=()->first.save(new FireAlarmMaintenance.Update(true,first.read().revision()),"switch");
   var crossed=dashboard.snapshot();check(Boolean.FALSE.equals(crossed.get("available"))&&((List<?>)crossed.get("rows")).isEmpty(),"in-flight read crossing pause is discarded");
   first.save(new FireAlarmMaintenance.Update(false,first.read().revision()),"operator");
   queries.failure=new RuntimeException("database being restored");
   check(Boolean.FALSE.equals(dashboard.snapshot().get("available")),"database failure crossing pause returns new paused control");check(PageHelper.getLocalPage()==null,"pagination cleared on failure");
   queries.during=()->{};queries.failure=null;
   var revision=first.read().revision();var successes=new AtomicInteger();var pool=Executors.newFixedThreadPool(2);
   try {var a=pool.submit(()->{try{first.save(new FireAlarmMaintenance.Update(false,revision),"one");successes.incrementAndGet();}catch(ServiceException expected){}});var b=pool.submit(()->{try{second.save(new FireAlarmMaintenance.Update(false,revision),"two");successes.incrementAndGet();}catch(ServiceException expected){}});a.get();b.get();}finally{pool.shutdown();}
   check(successes.get()==1,"Lua compare-and-set accepts one concurrent transition");
   var permission=new Permissions();
   try(var context=new AnnotationConfigApplicationContext()) {
    context.register(Security.class);context.registerBean("ss",Permissions.class,()->permission);context.registerBean(FireAlarmMaintenanceController.class,()->new FireAlarmMaintenanceController(first,dashboard));context.refresh();
    var user=new SysUser();user.setUserId(22L);user.setUserName("fixture");var login=new LoginUser(22L,100L,user,Set.of());SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login,"",List.of()));
    var controller=context.getBean(FireAlarmMaintenanceController.class);
    for(var grants:List.of(Set.<String>of(),Set.of("fire:alarms:maintenance"))) {permission.allowed=grants;try{controller.state();throw new AssertionError("unauthorized read");}catch(AccessDeniedException expected){checks++;}try{controller.snapshot();throw new AssertionError("unauthorized snapshot");}catch(AccessDeniedException expected){checks++;}}
    permission.allowed=Set.of("fire:alarms:list");check(controller.state().get("code").equals(200),"all record viewers can read control");
    try{controller.save(new FireAlarmMaintenance.Update(true,first.read().revision()));throw new AssertionError("viewer changed global state");}catch(AccessDeniedException expected){checks++;}
    permission.allowed=Set.of("fire:alarms:list","fire:alarms:maintenance");check(controller.save(new FireAlarmMaintenance.Update(true,first.read().revision())).get("code").equals(200),"authorized operator can pause");
   } finally {SecurityContextHolder.clearContext();}
   factory.destroy();
   try{first.read();throw new AssertionError("unavailable Redis was treated as active");}catch(ServiceException expected){checks++;}
   System.out.println("ALARM_MAINTENANCE_OK checks="+checks+"; real isolated Redis/CAS, shared persistent revision, no SQL while paused, global stream hint, stale snapshot/failure discard, permissions; businessDatabaseAccessed=false");
  } finally {updates.destroy();factory.destroy();}
 }
}
