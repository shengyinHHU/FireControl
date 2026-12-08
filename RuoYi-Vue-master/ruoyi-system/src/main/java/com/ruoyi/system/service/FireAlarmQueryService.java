package com.ruoyi.system.service;

import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import org.springframework.stereotype.Service;
import com.ruoyi.common.annotation.DataScope;
import com.ruoyi.system.domain.FireAccessQuery;
import com.ruoyi.system.mapper.Fire119Mapper;
import com.ruoyi.system.fire.Fire119Properties;

@Service
public class FireAlarmQueryService {
 @org.springframework.beans.factory.annotation.Autowired(required=false)
 private com.ruoyi.system.fire.Fire119Synchronizer synchronizer;
 @org.springframework.beans.factory.annotation.Autowired private FireWorkflowStore workflow;
 private final Fire119Mapper mapper;private final Fire119Properties config;
 private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
 public FireAlarmQueryService(Fire119Mapper m,Fire119Properties p){mapper=m;config=p;}
 private void normalize(Map<String,Object> row){
  for(var entry:row.entrySet()){
   Object v=entry.getValue();
   if(v instanceof java.sql.Timestamp t)entry.setValue(t.toLocalDateTime().format(TIME));
   else if(v instanceof LocalDateTime t)entry.setValue(t.format(TIME));
   else if(v instanceof Date t)entry.setValue(t.toInstant().atZone(ZoneId.of("Asia/Shanghai")).format(TIME));
  }
  if("119".equals(row.get("sourceCode")) && row.get("boundaryDistanceM") instanceof Number n)row.put("boundaryReview",n.doubleValue()<=1.0);
  row.put("isSimulation",Boolean.TRUE.equals(row.get("isSimulation")) || row.get("isSimulation") instanceof Number n && n.intValue()==1);
  row.remove("dept_id");row.remove("supervisor_user_id");row.put("dataSource","database");
 }
 @DataScope(deptAlias="a",userAlias="a",userField="supervisor_user_id",permission="fire:alarms:list")
 public List<Map<String,Object>> alarms(FireAccessQuery q){
  q.getParams().put("sourceSystem",config.getSourceSystem());q.getParams().put("dachangOnly",config.isDachangOnly());q.getParams().put("geofenceVersion",com.ruoyi.system.fire.Fire119Boundary.scopeVersion(config.getSourceCoordinateSystem()));q.getParams().put("workflowPendingStates",workflow.pendingStates());List<Map<String,Object>> rows=mapper.alarms(q);rows.forEach(this::normalize);workflow.enrich(rows);return rows;
 }
 @DataScope(deptAlias="a",userAlias="a",userField="supervisor_user_id",permission="fire:alarms:list")
 public Map<String,Object> status(FireAccessQuery q){
  q.getParams().put("sourceSystem",config.getSourceSystem());q.getParams().put("dachangOnly",config.isDachangOnly());q.getParams().put("geofenceVersion",com.ruoyi.system.fire.Fire119Boundary.scopeVersion(config.getSourceCoordinateSystem()));Map<String,Object> result=mapper.scopeCounts(q);normalize(result);
  result.put("dachangOnly",config.isDachangOnly());result.put("visibleCount",result.get(config.isDachangOnly()?"insideCount":"total"));
  Map<String,Object> state=mapper.syncState(config.getSourceSystem(),config.getRegionCode());
  if(state!=null){normalize(state);result.putAll(state);}
  result.put("fullIntervalSeconds",config.getFullIntervalSeconds());result.put("quickPages",config.getQuickPages());
  if(synchronizer!=null)result.putAll(synchronizer.runtimeStatus());
  result.put("enabled",config.isEnabled());result.put("intervalSeconds",config.getIntervalSeconds());result.put("boundaryMode",config.getBoundaryCoordinateMode());result.put("coordinateSystem",config.getSourceCoordinateSystem());return result;
 }
}
