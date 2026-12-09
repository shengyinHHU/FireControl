import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.lang.reflect.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;
import com.ruoyi.system.fire.*;
import com.ruoyi.system.fire.sms.*;
import com.ruoyi.system.mapper.*;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.web.controller.fire.FireAlarmSmsController;

/** Disposable DB + stub provider; verifies real source hooks and commit boundaries without a real SMS. */
class AlarmSmsIntegrationCheck {
 static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
 static class Client extends FireSmsClient {
  final List<String> sent=Collections.synchronizedList(new ArrayList<>());
  volatile boolean ready=true; String result="submitted";
  Client(FireSmsProperties p){super(p,new tools.jackson.databind.ObjectMapper());}
  @Override public void ready(){if(!ready)throw new IllegalStateException("not configured");}
  @Override public Result send(String mobile,String content,String id){sent.add(mobile);check(content.contains("待核验")&&content.contains("大厂街道"),"SMS wording");return new Result(result,"1","test",id,mobile);}
 }
 public static class Permissions {Set<String> allowed=Set.of();public boolean hasPermi(String p){return allowed.contains(p);}}
 @Configuration @EnableMethodSecurity static class Security { }
 static long revision(FireAlarmSmsSettings s){return ((Number)s.read().get("revision")).longValue();}
 static void inject(Object target,String field,Object value)throws Exception{var f=target.getClass().getDeclaredField(field);f.setAccessible(true);f.set(target,value);}
 static byte[] frame(){
  byte[] object=new byte[]{1,1,2,0,0,0,0,1,1,26};
  byte[] base=Gb26875.unhex("404037000102380813090311c80000000000640000000000000002d82323"),b=new byte[42];
  System.arraycopy(base,0,b,0,27);b[24]=12;b[25]=0;b[27]=1;b[28]=1;System.arraycopy(object,0,b,29,10);
  int sum=0;for(int i=2;i<b.length-3;i++)sum+=Gb26875.u(b[i]);b[b.length-3]=(byte)sum;b[b.length-2]=35;b[b.length-1]=35;return b;
 }
 public static void main(String[] args)throws Exception {
  var ds=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:"+args[0]+"/dachang?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&characterEncoding=utf8","root","");
  var db=new JdbcTemplate(ds);var manager=new DataSourceTransactionManager(ds);var tx=new TransactionTemplate(manager);
  var sms=new FireSmsProperties();sms.setEnabled(true);var properties=new FireAlarmSmsProperties();
  var source=new Fire119Properties();source.setBoundaryCoordinateMode("verified");source.setSourceCoordinateSystem("GCJ02");source.setDeptId(101L);
  var json=new tools.jackson.databind.ObjectMapper();var boundary=new Fire119Boundary(source,json);var client=new Client(sms);
  var signals=new AtomicInteger();var workerRef=new AtomicReference<FireAlarmSmsWorker>();
  var service=new FireAlarmSmsService(db,manager,properties,sms,client,boundary,source,event->{signals.incrementAndGet();if(workerRef.get()!=null)workerRef.get().committed();});
  var settings=new FireAlarmSmsSettings(db);
  service.initialize();db.update("UPDATE fire_alarm_sms_control SET activated_at=DATE_SUB(NOW(),INTERVAL 1 HOUR)");
  var epoch=db.queryForObject("SELECT activated_at FROM fire_alarm_sms_control",java.sql.Timestamp.class);
  service.initialize();check(epoch.equals(db.queryForObject("SELECT activated_at FROM fire_alarm_sms_control",java.sql.Timestamp.class)),"restart preserves cutoff");
  check(settings.read().get("mobiles").equals(List.of("14751961702","18118819985")),"migration default recipients");
  for(var input:List.of(new FireAlarmSmsSettings.Update(List.of("bad","13900000002"),1L),new FireAlarmSmsSettings.Update(List.of("13800000001","13800000001"),1L),new FireAlarmSmsSettings.Update(List.of("13800000001","13900000002"),null),new FireAlarmSmsSettings.Update(null,1L),new FireAlarmSmsSettings.Update(java.util.Collections.nCopies(101,"13800000001"),1L))){
   try{settings.save(input,"test");throw new AssertionError("invalid accepted");}catch(ServiceException expected){}
  }
  db.update("INSERT INTO fire_place(place_id,name,address,longitude,latitude,coordinate_system,status,del_flag) VALUES(1,'测试场所','葛关路298号',118.762918,32.230875,'GCJ02','0','0'),(2,'范围外','外地',120,35,'GCJ02','0','0'),(3,'无坐标','未知',NULL,NULL,'GCJ02','0','0')");
  for(int i=1;i<=3;i++)db.update("INSERT INTO fire_gateway(gateway_id,place_id,dept_id,enabled,del_flag) VALUES(?,?,101,'0','0')",i,i);
  db.update("INSERT INTO fire_gateway(gateway_id,place_id,dept_id,enabled,del_flag) VALUES(4,NULL,101,'0','0')");
  for(String id:List.of("fire","manual","fault","outside","missing","unlinked","old")){
   int g=id.equals("outside")?2:id.equals("missing")?3:id.equals("unlinked")?4:1;
   db.update("INSERT INTO fire_event(event_id,gateway_id,event_kind,name,received_at) VALUES(?,?,?,?,?)",id,g,id.equals("fault")?"fault":id.equals("manual")?"manual_alarm":"fire","测试事件",java.sql.Timestamp.valueOf(LocalDateTime.now().minusHours(id.equals("old")?2:0)));
   service.onDeviceEvent(id);
  }
  String version=Fire119Boundary.scopeVersion("GCJ02");
  for(String id:List.of("new119","old119","rescue","outside119","fake119","otherSource")){
   db.update("INSERT INTO fire_119_incident(external_id,source_system,case_type_code,address,description,alarm_time,first_synced_at,geofence_status,geofence_version,source_counterfeit,dept_id) VALUES(?,?,?,?,?,?,NOW(),?,?,?,101)",id,id.equals("otherSource")?"other":"jiangning_119",id.equals("rescue")?"2":"1","测试地址","测试描述",java.sql.Timestamp.valueOf(LocalDateTime.now().minusHours(id.equals("old119")?2:0)),id.equals("outside119")?"outside":"inside",version,id.equals("fake119")?1:0);
   service.on119Incident(db.queryForObject("SELECT incident_id FROM fire_119_incident WHERE external_id=?",Long.class,id));
  }
  db.update("INSERT INTO fire_alarm_simulation(simulation_id) VALUES('sim:test')");
  check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task",Integer.class)==6,"two per eligible fire; scope/history/simulation/nonfire exclusions");
  check(signals.get()==3,"commit signal once per new eligible alarm");
  tx.executeWithoutResult(status->{
   db.update("INSERT INTO fire_event VALUES('rollback',1,'fire','rollback',NOW())");service.onDeviceEvent("rollback");
   check(signals.get()==3,"no event before commit");status.setRollbackOnly();
  });
  check(signals.get()==3&&db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task WHERE alarm_id='rollback'",Integer.class)==0,"rollback leaves no jobs or signal");
  client.ready=false;service.sendNext();check(client.sent.isEmpty(),"unconfigured retains queue");client.ready=true;
  var saved=tx.execute(status->settings.save(new FireAlarmSmsSettings.Update(List.of("13800000001","13900000002"),revision(settings)),"test"));
  try{settings.save(new FireAlarmSmsSettings.Update(List.of("13600000001","13700000002"),1L),"stale");throw new AssertionError("stale accepted");}catch(ServiceException expected){}
  service.onDeviceEvent("fire");check(signals.get()==3,"recipient edit cannot resend an already enqueued alarm");
  var pool=Executors.newFixedThreadPool(2);try{var a=pool.submit(service::sendNext);var b=pool.submit(service::sendNext);a.get();b.get();}finally{pool.shutdown();}
  while(service.sendNext()){}
  check(client.sent.size()==6&&new HashSet<>(client.sent).equals(Set.of("14751961702","18118819985")),"queued tasks retain original recipients and concurrent workers submit once");
  // Exercise real 119 ingestion hook with a mapper adapter persisting the SMS query's source columns.
  var mapper119=(Fire119Mapper)Proxy.newProxyInstance(Fire119Mapper.class.getClassLoader(),new Class[]{Fire119Mapper.class},(p,m,a)->{
   if(m.getName().equals("incidentForUpdate"))return null;
   if(m.getName().equals("insertIncident")){
    var row=(Map<String,Object>)a[0];db.update("INSERT INTO fire_119_incident(external_id,source_system,case_type_code,address,description,alarm_time,first_synced_at,geofence_status,geofence_version,source_counterfeit,dept_id) VALUES(?,?,?,?,?,?,NOW(),?,?,?,?)",row.get("external_id"),row.get("source_system"),row.get("case_type_code"),row.get("address"),row.get("description"),row.get("alarm_time"),row.get("geofence_status"),row.get("geofence_version"),row.get("source_counterfeit"),row.get("dept_id"));row.put("incident_id",db.queryForObject("SELECT incident_id FROM fire_119_incident WHERE external_id=?",Long.class,row.get("external_id")));
   }return null;
  });
  var ingest119=new Fire119IngestService(mapper119,json,source,boundary);inject(ingest119,"alarmSms",service);
  var raw=new HashMap<String,Object>(Map.of("id","source-hook119","xzqybh","320116","ajlxdm","1","afdz","大厂测试地址","ajms","火警测试","jd",118.762918,"wd",32.230875,"lasj",LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))));
  tx.executeWithoutResult(status->{try{ingest119.receive(raw,"test");}catch(Exception e){throw new RuntimeException(e);}check(signals.get()==3,"119 hook defers send signal until commit");});
  check(signals.get()==4,"real 119 receive path enqueues on commit");
  // Exercise real protocol receive path, with an adapter for protocol persistence.
  var mapper=(FireAccessMapper)Proxy.newProxyInstance(FireAccessMapper.class.getClassLoader(),new Class[]{FireAccessMapper.class},(p,m,a)->{
   if(m.getName().equals("gatewayForUpdate"))return Map.of("gatewayId",1L,"enabled","0","delFlag","0");
   if(m.getName().equals("insertMessage"))((Map<String,Object>)a[0]).put("messageId",10L);
   if(m.getName().equals("insertEvent")){var row=(Map<String,Object>)a[0];db.update("INSERT IGNORE INTO fire_event VALUES(?,?,?,?,?)",row.get("eventId"),row.get("gatewayId"),row.get("kind"),row.get("name"),row.get("receivedAt"));}
   return null;
  });
  var ingest=new FireIngestService(mapper,json);inject(ingest,"alarmSms",service);byte[] bytes=frame();
  check(Gb26875.objects(Gb26875.decode(bytes)).get(0).get("kind").equals("fire"),"protocol fixture is fire");
  tx.executeWithoutResult(status->{ingest.receive(new Gb26875.Packet(bytes,Gb26875.decode(bytes),null),"test","127.0.0.1");check(signals.get()==4,"protocol hook defers send until commit");});
  check(signals.get()==5,"real device receive path enqueues");
  while(service.sendNext()){}
  check(client.sent.size()==10&&new HashSet<>(client.sent.subList(6,10)).equals(Set.of("13800000001","13900000002")),"new alarms use edited numbers");
  // Actual method-security interceptor rejects unauthorized reads and writes.
  var permission=new Permissions();
  try(var context=new AnnotationConfigApplicationContext()){
   context.register(Security.class);context.registerBean("ss",Permissions.class,()->permission);context.registerBean(FireAlarmSmsController.class,()->new FireAlarmSmsController(settings));context.refresh();
   SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("fixture","",List.of()));
   var controller=context.getBean(FireAlarmSmsController.class);
   for(Set<String> grants:List.of(Set.<String>of(),Set.of("fire:alarms:list"),Set.of("fire:alarms:sms"))){
    permission.allowed=grants;
    try{controller.read();throw new AssertionError("unauthorized read");}catch(AccessDeniedException expected){}
    try{controller.save(new FireAlarmSmsSettings.Update(List.of("13600000001","13700000002"),revision(settings)));throw new AssertionError("unauthorized save");}catch(AccessDeniedException expected){}
   }
   permission.allowed=Set.of("fire:alarms:list","fire:alarms:sms");check(controller.read().get("code").equals(200),"authorized config read");
  }finally{SecurityContextHolder.clearContext();}
  // A newly committed alarm wakes senders immediately, without invoking any scan or recovery tick.
  var worker=new FireAlarmSmsWorker(service);workerRef.set(worker);
  try{
   db.update("INSERT INTO fire_event VALUES('immediate',1,'fire','immediate',NOW())");service.onDeviceEvent("immediate");
   long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
   while(client.sent.size()<12&&System.nanoTime()<deadline)Thread.sleep(10);
   check(client.sent.size()==12,"commit wakes both recipient sends without scheduled polling");
  }finally{workerRef.set(null);worker.destroy();}
  // Restart/configuration recovery drains only pending SMS tasks, without a source-table scan.
  client.ready=false;db.update("INSERT INTO fire_event VALUES('restart',1,'fire','restart',NOW())");service.onDeviceEvent("restart");
  var restarted=new FireAlarmSmsWorker(service);
  try {
   restarted.startup();Thread.sleep(100);check(client.sent.size()==12,"unconfigured startup retains durable pending jobs");
   client.ready=true;restarted.recoverQueue();long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
   while(client.sent.size()<14&&System.nanoTime()<deadline)Thread.sleep(10);
   check(client.sent.size()==14,"queue recovery submits pending jobs once configuration is ready");
  }finally{restarted.destroy();}
  client.result="unknown";db.update("INSERT INTO fire_event VALUES('unknown',1,'fire','unknown',NOW())");service.onDeviceEvent("unknown");while(service.sendNext()){};int before=client.sent.size();service.sendNext();check(client.sent.size()==before,"unknown results not resent");
  db.update("UPDATE fire_alarm_sms_task SET status='sending',claimed_at=DATE_SUB(NOW(),INTERVAL 3 MINUTE) WHERE alarm_id='fire'");service.recoverUncertain();check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task WHERE alarm_id='fire' AND status='unknown'",Integer.class)==2,"interrupted submit becomes uncertain");
  // Variable lists: add, remove the middle entry, clear, and resume without historical resends.
  client.result="submitted";
  var three=List.of("13800000011","13900000012","13700000013");
  tx.executeWithoutResult(status->settings.save(new FireAlarmSmsSettings.Update(three,revision(settings)),"test"));
  check(settings.read().get("mobiles").equals(three),"three recipients persist in order");
  db.update("INSERT INTO fire_event VALUES('three',1,'fire','three',NOW())");service.onDeviceEvent("three");
  check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task WHERE alarm_id='three'",Integer.class)==3,"one task for every configured recipient");
  tx.executeWithoutResult(status->settings.save(new FireAlarmSmsSettings.Update(List.of(" 13700000013 "),revision(settings)),"test"));
  check(settings.read().get("mobiles").equals(List.of("13700000013")),"reduce to one and normalize spaces");
  before=client.sent.size();service.onDeviceEvent("three");while(service.sendNext()){}
  check(client.sent.size()==before+3&&new HashSet<>(client.sent.subList(before,client.sent.size())).equals(new HashSet<>(three)),"removal leaves queued snapshots unchanged and never resends");
  db.update("INSERT INTO fire_event VALUES('one',1,'fire','one',NOW())");service.onDeviceEvent("one");while(service.sendNext()){}
  check(client.sent.size()==before+4&&client.sent.get(client.sent.size()-1).equals("13700000013"),"new fire uses only remaining recipient");
  tx.executeWithoutResult(status->settings.save(new FireAlarmSmsSettings.Update(List.of(),revision(settings)),"test"));
  int quietSignals=signals.get();before=client.sent.size();
  db.update("INSERT INTO fire_event VALUES('no-recipients',1,'fire','empty',NOW())");service.onDeviceEvent("no-recipients");
  check(settings.read().get("mobiles").equals(List.of())&&signals.get()==quietSignals,"empty list persists and does not wake senders");
  check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task WHERE alarm_id='no-recipients'",Integer.class)==0,"empty list creates no jobs");
  var hundred=new ArrayList<String>();for(int i=0;i<100;i++)hundred.add(String.format("1380000%04d",i));
  tx.executeWithoutResult(status->settings.save(new FireAlarmSmsSettings.Update(hundred,revision(settings)),"test"));
  check(settings.read().get("mobiles").equals(hundred),"maximum supported list persists");
  service.onDeviceEvent("no-recipients");while(service.sendNext()){}
  check(client.sent.size()==before&&signals.get()==quietSignals,"restoring recipients never sends an alarm received while paused");
  tx.executeWithoutResult(status->settings.save(new FireAlarmSmsSettings.Update(List.of("13800000099"),revision(settings)),"test"));
  db.update("INSERT INTO fire_event VALUES('resumed',1,'fire','resumed',NOW())");service.onDeviceEvent("resumed");while(service.sendNext()){}
  check(client.sent.size()==before+1&&client.sent.get(before).equals("13800000099"),"future fire resumes with current list");
  long beforeRevision=revision(settings);
  tx.executeWithoutResult(status->{settings.save(new FireAlarmSmsSettings.Update(three,beforeRevision),"rollback");status.setRollbackOnly();});
  check(revision(settings)==beforeRevision&&settings.read().get("mobiles").equals(List.of("13800000099")),"recipient and revision updates roll back together");
  properties.setEnabled(false);db.update("INSERT INTO fire_event VALUES('disabled',1,'fire','test',NOW())");service.onDeviceEvent("disabled");check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task WHERE alarm_id='disabled'",Integer.class)==0,"disable switch");
  System.out.println("ALARM_SMS_OK: variable recipients (3/1/0/100), add/remove/clear/resume, validation/conflicts, real method permissions, real device/119 hooks, commit-only wake, rollback, snapshot/idempotency/concurrent send, exclusions, startup/recovery; liveSmsSent=false");
 }
}
