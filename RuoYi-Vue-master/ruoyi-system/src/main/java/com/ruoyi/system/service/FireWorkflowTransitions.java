package com.ruoyi.system.service;
import java.util.*;
public final class FireWorkflowTransitions {
 public static List<String> actions(String s){return switch(s){case "intake"->List.of("submit");case "duty_review","team_review","chief_sign"->List.of("approve","reject");case "tracking"->List.of("progress","request_close");case "closure_review"->List.of("close","reject");default->List.of();};}
 public static String next(String s,String a,String category){if(!actions(s).contains(a))throw new IllegalArgumentException("当前阶段不支持此操作");if(a.equals("reject"))return "intake";return switch(s){case "intake"->{if(!List.of("ordinary","elevated").contains(category))throw new IllegalArgumentException("请选择事件类别");yield category.equals("ordinary")?"duty_review":"team_review";}case "duty_review"->"tracking";case "team_review"->"chief_sign";case "chief_sign"->"tracking";case "tracking"->a.equals("progress")?"tracking":"closure_review";case "closure_review"->"closed";default->throw new IllegalArgumentException("无效状态");};}
}
