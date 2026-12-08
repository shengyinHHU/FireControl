package com.ruoyi.system.fire;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
/** Conservative matching: enabled only after schema migration and review. */
@Component
@ConditionalOnProperty(name="fire.incident-place-match.enabled",havingValue="true")
public class Fire119PlaceMatcher {
 private final JdbcTemplate db;
 public Fire119PlaceMatcher(JdbcTemplate db){this.db=db;}
 public static String normalize(String s){
  String n=java.text.Normalizer.normalize(s==null?"":s,java.text.Normalizer.Form.NFKC).replaceAll("\\s+","");
  String[] digits={"一","二","三","四","五","六","七","八","九"};
  for(int i=20;i>=1;i--){String chinese=i==20?"二十":i>=10?"十"+(i==10?"":digits[i-11]):digits[i-1];n=n.replaceAll(chinese+"(?=村|栋|幢|号)",String.valueOf(i));}
  return n;
 }
 public static boolean safe(String address,String name){
  String a=normalize(address),n=normalize(name);
  return n.length()>=4&&a.contains(n)&&!a.matches(".*(附近|周边|对面|门口|路口|旁边|外侧|疑似|不详|以东|以西|以南|以北).*" );
 }
 @Scheduled(fixedDelayString="${fire.incident-place-match.interval-ms:60000}",initialDelay=30000)
 @Transactional
 public void match(){
  var places=db.queryForList("SELECT place_id,name FROM fire_place WHERE status='0' AND del_flag='0' AND place_type IN ('industry','highrise','commercial','elderly')");
  var rows=db.queryForList("SELECT incident_id,address,payload_hash FROM fire_119_incident WHERE place_id IS NULL AND geofence_status='inside'");
  for(var a:rows){String address=Objects.toString(a.get("address"),"");var hits=places.stream().filter(p->safe(address,Objects.toString(p.get("name"),""))).toList();if(hits.size()!=1)continue;
   var p=hits.get(0);int changed=db.update("UPDATE fire_119_incident SET place_id=?,place_match_method='auto',place_match_basis=?,place_checked_at=NOW(),place_checked_by=NULL WHERE incident_id=? AND place_id IS NULL AND payload_hash=? AND (place_match_method IS NULL OR place_match_method<>'manual')",p.get("place_id"),"唯一完整名称命中："+p.get("name"),a.get("incident_id"),a.get("payload_hash"));
   if(changed==1)db.update("INSERT INTO fire_alarm_place_history(alarm_id,place_id,operator_id,created_at) VALUES(?,?,0,NOW())","119:"+a.get("incident_id"),p.get("place_id"));
  }
 }
}
