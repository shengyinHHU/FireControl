package com.ruoyi.system.service;
import java.util.*;
public final class FireWorkflowTransitions {
 public static List<String> actions(String s){return switch(s){case "intake"->List.of("submit");case "closure_review"->List.of("close","reject");default->List.of();};}
 public static String next(String s,String a,String category){
  if(!actions(s).contains(a))throw new IllegalArgumentException("当前阶段不支持此操作");
  if(a.equals("reject"))return "intake";
  if(s.equals("intake")){if(!List.of("ordinary","elevated").contains(category))throw new IllegalArgumentException("请选择事件类别");return "closure_review";}
  return "closed";
 }
}
