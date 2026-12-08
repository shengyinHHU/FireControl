import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import com.ruoyi.system.fire.*;
import com.ruoyi.system.fire.sms.*;

/** Run only against the disposable database supplied by verify_alarm_sms.py. No real SMS client. */
class AlarmSmsIntegrationCheck {
 static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
 static class Client extends FireSmsClient {
  final List<String> sent=Collections.synchronizedList(new ArrayList<>());
  boolean ready=true; String result="submitted";
  Client(FireSmsProperties p){super(p,new tools.jackson.databind.ObjectMapper());}
  @Override public void ready(){if(!ready)throw new IllegalStateException("not configured");}
  @Override public Result send(String mobile,String content,String id){sent.add(mobile);check(content.contains("待核验")&&content.contains("大厂街道"),"SMS wording");return new Result(result,"1","test",id,mobile);}
 }
 public static void main(String[] args)throws Exception {
  var ds=new DriverManagerDataSource("jdbc:mysql://127.0.0.1:"+args[0]+"/dachang?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&characterEncoding=utf8","root","");
  var db=new JdbcTemplate(ds);var sms=new FireSmsProperties();sms.setEnabled(true);
  var properties=new FireAlarmSmsProperties();var source=new Fire119Properties();source.setBoundaryCoordinateMode("verified");source.setSourceCoordinateSystem("GCJ02");
  var boundary=new Fire119Boundary(source,new tools.jackson.databind.ObjectMapper());
  var client=new Client(sms);
  var service=new FireAlarmSmsService(db,new DataSourceTransactionManager(ds),properties,sms,client,boundary,source);
  service.discover();
  db.update("UPDATE fire_alarm_sms_control SET activated_at=DATE_SUB(NOW(),INTERVAL 1 HOUR)");
  var epoch=db.queryForObject("SELECT activated_at FROM fire_alarm_sms_control",java.sql.Timestamp.class);
  service.discover();check(epoch.equals(db.queryForObject("SELECT activated_at FROM fire_alarm_sms_control",java.sql.Timestamp.class)),"restart preserves activation");
  db.update("INSERT INTO fire_place(place_id,name,address,longitude,latitude,coordinate_system,status,del_flag) VALUES(1,'测试场所','葛关路298号',118.762918,32.230875,'GCJ02','0','0'),(2,'范围外','外地',120,35,'GCJ02','0','0'),(3,'无坐标','未知',NULL,NULL,'GCJ02','0','0')");
  for(int i=1;i<=3;i++)db.update("INSERT INTO fire_gateway(gateway_id,place_id,dept_id,enabled,del_flag) VALUES(?,?,101,'0','0')",i,i);
  db.update("INSERT INTO fire_gateway(gateway_id,place_id,dept_id,enabled,del_flag) VALUES(4,NULL,101,'0','0')");
  for(String id:List.of("fire","manual","fault","outside","missing","unlinked","old")){
   int g=id.equals("outside")?2:id.equals("missing")?3:id.equals("unlinked")?4:1;
   db.update("INSERT INTO fire_event(event_id,gateway_id,event_kind,name,received_at) VALUES(?,?,?,?,?)",id,g,id.equals("fault")?"fault":id.equals("manual")?"manual_alarm":"fire","测试事件",java.sql.Timestamp.valueOf(LocalDateTime.now().minusHours(id.equals("old")?2:0)));
  }
  String version=Fire119Boundary.scopeVersion("GCJ02");
  for(String id:List.of("new119","old119","rescue","outside119","fake119","otherSource"))db.update("INSERT INTO fire_119_incident(external_id,source_system,case_type_code,address,description,alarm_time,first_synced_at,geofence_status,geofence_version,source_counterfeit,dept_id) VALUES(?,?,?,?,?,?,NOW(),?,?,?,101)",id,id.equals("otherSource")?"other":"jiangning_119",id.equals("rescue")?"2":"1","测试地址","测试描述",java.sql.Timestamp.valueOf(LocalDateTime.now().minusHours(id.equals("old119")?2:0)),id.equals("outside119")?"outside":"inside",version,id.equals("fake119")?1:0);
  db.update("INSERT INTO fire_alarm_simulation(simulation_id) VALUES('sim:test')");
  service.discover();service.discover();
  check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task",Integer.class)==6,"two recipients per eligible alarm, excludes historical/outside/simulations/non-fire");
  check(db.queryForObject("SELECT COUNT(*) FROM fire_sms_record WHERE task_status='queued'",Integer.class)==6,"queued audit records visible");
  check(new HashSet<>(db.queryForList("SELECT DISTINCT mobiles FROM fire_sms_record",String.class)).equals(Set.of("14751961702","18118819985")),"fixed recipients");
  client.ready=false;service.sendNext();check(client.sent.isEmpty(),"configuration failure keeps jobs unsent");client.ready=true;
  var pool=Executors.newFixedThreadPool(2);try{var a=pool.submit(service::sendNext);var b=pool.submit(service::sendNext);a.get();b.get();}finally{pool.shutdown();}
  while(service.sendNext()){}check(client.sent.size()==6,"concurrent workers submit once per recipient");
  service.discover();service.sendNext();check(client.sent.size()==6,"repeat sync does not resend");
  db.update("UPDATE fire_place SET longitude=118.762918,latitude=32.230875 WHERE place_id=3");service.discover();check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task",Integer.class)==8,"scope can resolve later");
  client.result="unknown";service.sendNext();client.result="failed";service.sendNext();
  service.sendNext();check(client.sent.size()==8,"unknown and rejected messages not blindly resent");
  db.update("UPDATE fire_alarm_sms_task SET status='sending',claimed_at=DATE_SUB(NOW(),INTERVAL 3 MINUTE) WHERE alarm_id='fire'");service.recoverUncertain();
  check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task WHERE alarm_id='fire' AND status='unknown'",Integer.class)==2,"crashed sending marked uncertain");
  service.sendNext();check(client.sent.size()==8,"crash never triggers duplicate");
  properties.setEnabled(false);db.update("INSERT INTO fire_event(event_id,gateway_id,event_kind,name,received_at) VALUES('disabled',1,'fire','test',NOW())");service.discover();check(db.queryForObject("SELECT COUNT(*) FROM fire_alarm_sms_task WHERE alarm_id='disabled'",Integer.class)==0,"disable switch");
  System.out.println("ALARM_SMS_OK: scope/history/simulation exclusions, exact recipients, idempotency, concurrent claims, blocked configuration, uncertain recovery; liveSmsSent=false");
 }
}
