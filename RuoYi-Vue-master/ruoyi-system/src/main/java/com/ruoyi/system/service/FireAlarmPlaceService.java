package com.ruoyi.system.service;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.system.domain.*;
@Service
public class FireAlarmPlaceService {
 private final FireAlarmQueryService alarms; private final IFirePlaceService places; private final JdbcTemplate db;
 public FireAlarmPlaceService(FireAlarmQueryService a,IFirePlaceService p,JdbcTemplate d){alarms=a;places=p;db=d;}
 private Map<String,Object> alarm(String id){var q=new FireAccessQuery();q.setId(id);return alarms.alarms(q).stream().findFirst().orElseThrow(()->new ServiceException("警情不存在或无权访问"));}
 private static final Set<String> TYPES=Set.of("industry","highrise","commercial","elderly");
 private FirePlace place(long id){var q=new FirePlace();q.setPlaceId(id);return places.selectMapPlaces(q).stream().filter(p->TYPES.contains(p.getPlaceType())).findFirst().orElseThrow(()->new ServiceException("场所不存在、不属于四类场所或无权访问"));}
 private Map<String,Object> card(FirePlace p,int score,List<String> reasons){var q=new FirePlace();q.setPlaceId(p.getPlaceId());var r=new LinkedHashMap<String,Object>();r.put("placeId",p.getPlaceId().toString());r.put("name",p.getName());r.put("address",p.getAddress());r.put("score",score);r.put("reasons",reasons);r.put("contacts",places.selectContacts(q));return r;}
 public Map<String,Object> candidates(String id,String keyword){
  var a=alarm(id);var q=new FirePlace();var all=places.selectMapPlaces(q).stream().filter(p->TYPES.contains(p.getPlaceType())).toList();var rows=new ArrayList<Map<String,Object>>();
  String text=norm(Objects.toString(a.get("address"),""));
  String search=norm(keyword); if(search.length()>100)throw new ServiceException("搜索内容过长");
  for(var p:all){String name=norm(p.getName()),address=norm(p.getAddress());int score=0;var reasons=new ArrayList<String>();
   if(!search.isEmpty()){if(!name.contains(search)&&!address.contains(search))continue;score=1;reasons.add("手动搜索结果，请核实");}
   else {
    if(name.length()>=3&&text.contains(name)){score+=70;reasons.add("场所名称匹配");}
    double similarity=similarity(text,address);if(address.length()>=5&&text.contains(address)){score+=60;reasons.add("登记地址匹配");}else if(similarity>=0.45){score+=(int)(similarity*50);reasons.add("地址文字相似，请核对门牌楼栋");}
    if("valid".equals(a.get("coordinateStatus"))&&"GCJ02".equals(p.getCoordinateSystem())&&"valid".equals(p.getLocationStatus())&&p.getLongitude()!=null&&p.getLatitude()!=null){
     try{double distance=distance(Double.parseDouble(a.get("lng").toString()),Double.parseDouble(a.get("lat").toString()),p.getLongitude().doubleValue(),p.getLatitude().doubleValue());if(distance<=1000){if(score>=22)score+=(int)(20*(1-distance/1000));reasons.add("距警情约"+Math.round(distance)+"米");}}catch(RuntimeException ignored){}
    }
    if(score<22)continue;
   }
   var r=new LinkedHashMap<String,Object>();r.put("place",p);r.put("score",score);r.put("reasons",reasons);rows.add(r);
  }
  rows.sort(Comparator.<Map<String,Object>>comparingInt(r->((Number)r.get("score")).intValue()).reversed().thenComparingLong(r->((FirePlace)r.get("place")).getPlaceId()));
  var cards=new ArrayList<Map<String,Object>>();for(var r:rows.subList(0,Math.min(search.isEmpty()?3:20,rows.size())))cards.add(card((FirePlace)r.get("place"),((Number)r.get("score")).intValue(),(List<String>)r.get("reasons")));
  var result=new LinkedHashMap<String,Object>();result.put("candidates",cards);result.put("selected",null);
  String selected=Objects.toString(a.get("placeId"),"");
  if(!selected.isBlank()) { for(var p:all)if(p.getPlaceId().toString().equals(selected)){result.put("selected",card(p,0,List.of("警情已关联场所")));break;} }
  return result;
 }
 @Transactional public void link(String id,long placeId){alarm(id);place(placeId);
  if(!id.matches("119:[0-9]+"))throw new ServiceException("设备警情请在设备台账维护所属场所");
  long incidentId=Long.parseLong(id.substring(4));
  db.queryForList("SELECT incident_id FROM fire_119_incident WHERE incident_id=? FOR UPDATE",incidentId);
  db.update("UPDATE fire_119_incident SET place_id=?,place_match_method='manual',place_match_basis='人工核对确认',place_checked_by=?,place_checked_at=NOW() WHERE incident_id=?",placeId,SecurityUtils.getUserId(),incidentId);
  db.update("INSERT INTO fire_alarm_place_link(alarm_id,place_id,operator_id,updated_at) VALUES(?,?,?,NOW()) ON DUPLICATE KEY UPDATE place_id=VALUES(place_id),operator_id=VALUES(operator_id),updated_at=NOW()",id,placeId,SecurityUtils.getUserId());
  db.update("INSERT INTO fire_alarm_place_history(alarm_id,place_id,operator_id,created_at) VALUES(?,?,?,NOW())",id,placeId,SecurityUtils.getUserId());
 }
 static String norm(String s){return com.ruoyi.system.fire.Fire119PlaceMatcher.normalize(s).toLowerCase(Locale.ROOT).replaceAll("[\\s，,。;；()（）-]","").replace("南京市","").replace("江北新区","").replace("六合区","").replace("大厂街道","");}
 static Set<String> grams(String s){var r=new HashSet<String>();for(int i=0;i<s.length()-1;i++)r.add(s.substring(i,i+2));return r;}
 static double similarity(String a,String b){var x=grams(a);var y=grams(b);if(x.isEmpty()||y.isEmpty())return 0;int total=x.size()+y.size();x.retainAll(y);return 2.0*x.size()/total;}
 static double distance(double x,double y,double xx,double yy){double a=Math.toRadians(y),b=Math.toRadians(yy),d=Math.sin((b-a)/2),e=Math.sin(Math.toRadians(xx-x)/2);return 6371000*2*Math.asin(Math.sqrt(Math.min(1,d*d+Math.cos(a)*Math.cos(b)*e*e)));}
}
