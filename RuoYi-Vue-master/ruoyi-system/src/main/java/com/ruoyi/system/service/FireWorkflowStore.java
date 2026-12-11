package com.ruoyi.system.service;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import com.ruoyi.common.utils.SecurityUtils;
@Service public class FireWorkflowStore {
 public final JdbcTemplate db;
 public FireWorkflowStore(JdbcTemplate db){this.db=db;}
 public static String permission(String s){return switch(s){case "intake"->"intake";case "closure_review"->"close";default->"";};}
 public boolean pending(String s){
  if(permission(s).isEmpty())return false;
  if(SecurityUtils.isAdmin())return true;
  if(s.equals("closure_review") && SecurityUtils.getLoginUser().getUser().getRoles()!=null && SecurityUtils.getLoginUser().getUser().getRoles().stream().anyMatch(r->"fire_staff".equals(r.getRoleKey())))return false;
  return SecurityUtils.hasPermi("fire:workflow:"+permission(s));
 }
 public List<String> pendingStates(){return new ArrayList<>(java.util.stream.Stream.of("intake","closure_review").filter(this::pending).toList());}
 public void enrich(List<Map<String,Object>> rows){if(rows.isEmpty())return;String placeholders=String.join(",",Collections.nCopies(rows.size(),"?"));Map<String,Map<String,Object>> states=new HashMap<>();for(var r:db.queryForList("SELECT alarm_id,state,version FROM fire_alarm_workflow WHERE alarm_id IN ("+placeholders+")",rows.stream().map(r->r.get("id").toString()).toArray()))states.put(r.get("alarm_id").toString(),r);for(var r:rows){var w=states.get(r.get("id").toString());String s=w==null?(r.get("simulationHandledAt")!=null?"closed":"intake"):w.get("state").toString();r.put("workflowState",s);r.put("workflowVersion",w==null?0:w.get("version"));r.put("myPending",pending(s));}}
}
