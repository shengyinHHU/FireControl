package com.ruoyi.system.fire.sms;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.ruoyi.system.fire.*;

/** Durable per-recipient outbox. No browser session or SecurityUtils identity is required. */
@Service
public class FireAlarmSmsService {
    private static final String RULE = "dachang-fire-v1";
    private static final List<Recipient> RECIPIENTS = List.of(
            new Recipient("黄科", "14751961702"), new Recipient("戴主任", "18118819985"));
    private record Recipient(String name, String mobile) { }
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final FireAlarmSmsProperties config;
    private final FireSmsProperties sms;
    private final FireSmsClient client;
    private final Fire119Boundary boundary;
    private final Fire119Properties source;

    public FireAlarmSmsService(JdbcTemplate db, PlatformTransactionManager manager,
            FireAlarmSmsProperties config, FireSmsProperties sms, FireSmsClient client,
            Fire119Boundary boundary, Fire119Properties source) {
        this.db=db; this.tx=new TransactionTemplate(manager); this.config=config; this.sms=sms;
        this.client=client; this.boundary=boundary; this.source=source;
    }

    /** Reads only committed source rows. Each discovery transaction records BOTH recipients atomically. */
    public void discover() {
        if (!config.isEnabled()) return;
        db.update("INSERT IGNORE INTO fire_alarm_sms_control(rule_id,activated_at) VALUES(?,NOW(6))",RULE);
        var since=db.queryForObject("SELECT activated_at FROM fire_alarm_sms_control WHERE rule_id=?",java.sql.Timestamp.class,RULE);
        // Do not accidentally notify old 119 records first encountered during a full historical resync.
        var incidents=db.queryForList("""
            SELECT CONCAT('119:',i.incident_id) alarm_id,i.dept_id,i.address,i.description,
                   DATE_FORMAT(i.alarm_time,'%Y-%m-%d %H:%i:%s') event_time,'119火警' source_name
            FROM fire_119_incident i
            WHERE i.source_system=? AND i.case_type_code='1' AND COALESCE(i.source_counterfeit,0)=0
              AND i.first_synced_at>=? AND i.alarm_time>=?
              AND i.geofence_status='inside' AND i.geofence_version=?
              AND NOT EXISTS(SELECT 1 FROM fire_alarm_sms_task t WHERE t.alarm_id=CONCAT('119:',i.incident_id))
            ORDER BY i.incident_id LIMIT 100
            """,source.getSourceSystem(),since,since,Fire119Boundary.scopeVersion(source.getSourceCoordinateSystem()));
        incidents.forEach(this::enqueue);

        // Same verified boundary as the map; a guessed name or an unbound gateway is not a street match.
        var places=db.queryForList("SELECT place_id,longitude,latitude,coordinate_system FROM fire_place WHERE status='0' AND del_flag='0'");
        List<Object> ids=new ArrayList<>();
        for(var place:places) {
            var map=Fire119Coordinates.toMap(decimal(place.get("longitude")),decimal(place.get("latitude")),Objects.toString(place.get("coordinate_system"),""));
            if(map!=null && "inside".equals(boundary.match(map[0],map[1]).status())) ids.add(place.get("place_id"));
        }
        if(ids.isEmpty()) return;
        String marks=String.join(",",Collections.nCopies(ids.size(),"?"));
        List<Object> parameters=new ArrayList<>(ids); parameters.add(since);
        var events=db.queryForList("""
            SELECT e.event_id alarm_id,COALESCE(g.dept_id,p.dept_id) dept_id,
                   CONCAT(p.name,' ',COALESCE(p.address,'')) address,e.name description,
                   DATE_FORMAT(e.received_at,'%Y-%m-%d %H:%i:%s') event_time,'设备火警上报' source_name
            FROM fire_event e JOIN fire_gateway g ON g.gateway_id=e.gateway_id
            JOIN fire_place p ON p.place_id=g.place_id
            WHERE g.enabled='0' AND g.del_flag='0' AND p.place_id IN ("""+marks+"""
            ) AND e.event_kind IN ('fire','manual_alarm') AND e.received_at>=?
              AND NOT EXISTS(SELECT 1 FROM fire_alarm_sms_task t WHERE t.alarm_id=e.event_id)
            ORDER BY e.received_at,e.event_id LIMIT 100
            """,parameters.toArray());
        events.forEach(this::enqueue);
        // fire_alarm_simulation is intentionally never queried.
    }

    private void enqueue(Map<String,Object> row) {
        String body="大厂街道火情通知（待核验）。来源："+text(row,"source_name")
                +"；时间："+text(row,"event_time")+"；位置："+limit(text(row,"address"),240)
                +"；情况："+limit(text(row,"description"),160)+"。请及时核查处置。";
        String content=sms.getSignature()+body;
        // Never silently remove the address or pending-verification wording to satisfy an invalid limit.
        tx.executeWithoutResult(status -> {
            for(var recipient:RECIPIENTS) {
                String id=UUID.randomUUID().toString();
                int inserted=db.update("INSERT IGNORE INTO fire_alarm_sms_task(task_id,alarm_id,recipient_name,mobile) VALUES(?,?,?,?)",id,row.get("alarm_id"),recipient.name(),recipient.mobile());
                if(inserted==0) continue;
                db.update("""
                    INSERT INTO fire_sms_record(request_id,content_hash,smsid,sender_user_id,sender_name,dept_id,
                      recipient_type,source_id,recipient_name,source_name,mobiles,content,task_status,delivery_status,
                      result_text,create_time,update_time)
                    VALUES(?,?,?,0,'火警自动通知',?,'alarm',0,?,?,?,?,'queued','unconfirmed','等待后台提交；短信服务未就绪时保留队列',NOW(),NOW())
                    """,id,hash(content),id.replace("-",""),row.get("dept_id"),recipient.name(),
                    limit(text(row,"source_name")+" / "+text(row,"address")+" / "+text(row,"alarm_id"),255),recipient.mobile(),content);
            }
        });
    }

    /** A crashed or timed-out submission must never be automatically retried without vendor idempotency. */
    public void recoverUncertain() {
        if(!config.isEnabled()) return;
        tx.executeWithoutResult(status -> {
            db.update("""
                UPDATE fire_sms_record s JOIN fire_alarm_sms_task t ON s.request_id=t.task_id AND s.sender_user_id=0
                SET s.task_status='unknown',s.result_text='提交进程中断，结果待核对；为避免重复通知，未自动重发',s.update_time=NOW()
                WHERE t.status='sending' AND t.claimed_at<DATE_SUB(NOW(),INTERVAL 2 MINUTE)
                """);
            db.update("UPDATE fire_alarm_sms_task SET status='unknown',updated_at=NOW(6) WHERE status='sending' AND claimed_at<DATE_SUB(NOW(),INTERVAL 2 MINUTE)");
        });
    }

    public boolean sendNext() {
        if(!config.isEnabled()) return false;
        try { client.ready(); } catch(RuntimeException notConfigured) { return false; }
        Map<String,Object> job=tx.execute(status -> {
            var rows=db.queryForList("SELECT task_id FROM fire_alarm_sms_task WHERE status='queued' ORDER BY created_at,task_id LIMIT 1 FOR UPDATE SKIP LOCKED");
            if(rows.isEmpty()) return null;
            String id=rows.get(0).get("task_id").toString();
            var data=db.queryForMap("SELECT request_id,mobiles,content,smsid FROM fire_sms_record WHERE sender_user_id=0 AND request_id=?",id);
            db.update("UPDATE fire_alarm_sms_task SET status='sending',claimed_at=NOW(6),updated_at=NOW(6) WHERE task_id=?",id);
            db.update("UPDATE fire_sms_record SET task_status='pending',result_text='正在提交短信平台',update_time=NOW() WHERE sender_user_id=0 AND request_id=?",id);
            return data;
        });
        if(job==null) return false;
        String id=text(job,"request_id"),content=text(job,"content");
        FireSmsClient.Result result;
        if(content.length()>sms.getMaxContentLength()) result=new FireSmsClient.Result("failed","","通知内容超过短信长度配置，未向平台提交","","");
        else {
            try { result=client.send(text(job,"mobiles"),content,text(job,"smsid")); }
            catch(RuntimeException ex) { result=new FireSmsClient.Result("unknown","","提交异常，结果待核对；未自动重发","",""); }
        }
        final var outcome=result;
        tx.executeWithoutResult(status -> {
            db.update("UPDATE fire_alarm_sms_task SET status=?,updated_at=NOW(6) WHERE task_id=?",outcome.status(),id);
            db.update("""
                UPDATE fire_sms_record SET task_status=?,platform_code=?,result_text=?,platform_task_id=?,accepted_phones=?,update_time=NOW()
                WHERE sender_user_id=0 AND request_id=?
                """,outcome.status(),limit(outcome.code(),16),limit(outcome.message(),500),limit(outcome.taskId(),128),limit(outcome.acceptedPhones(),255),id);
        });
        return true;
    }
    private static BigDecimal decimal(Object value) { return value==null?null:new BigDecimal(value.toString()); }
    private static String text(Map<String,Object> row,String key) { return Objects.toString(row.get(key),"未提供"); }
    private static String limit(String s,int n) { return s==null?"":s.substring(0,Math.min(s.length(),n)); }
    private static String hash(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch(Exception ex) { throw new IllegalStateException(ex); }
    }
}
