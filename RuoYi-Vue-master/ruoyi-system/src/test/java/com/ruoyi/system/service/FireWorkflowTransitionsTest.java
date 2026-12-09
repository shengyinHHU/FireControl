package com.ruoyi.system.service;
public class FireWorkflowTransitionsTest {
 static void equal(String expected,String actual){if(!expected.equals(actual))throw new AssertionError(expected+" != "+actual);}
 static void invalid(String state,String action,String category){try{FireWorkflowTransitions.next(state,action,category);throw new AssertionError("Accepted illegal transition");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args){
 for(String category:new String[]{"ordinary","elevated"}){String s=FireWorkflowTransitions.next("intake","submit",category);equal(category.equals("ordinary")?"duty_review":"initial_response",s);if(category.equals("elevated")){s=FireWorkflowTransitions.next(s,"prepare",category);equal("team_review",s);}s=FireWorkflowTransitions.next(s,"approve",category);if(category.equals("elevated")){equal("chief_sign",s);s=FireWorkflowTransitions.next(s,"approve",category);}equal("reporting",s);s=FireWorkflowTransitions.next(s,"report",category);equal("tracking",s);equal("tracking",FireWorkflowTransitions.next(s,"progress",category));s=FireWorkflowTransitions.next(s,"request_close",category);equal("closure_review",s);equal("closed",FireWorkflowTransitions.next(s,"close",category));}
 for(String s:new String[]{"duty_review","team_review","chief_sign","closure_review"})equal("intake",FireWorkflowTransitions.next(s,"reject","ordinary"));
 invalid("intake","submit","invalid");invalid("intake","close","ordinary");invalid("tracking","approve","ordinary");for(String a:new String[]{"submit","approve","reject","progress","request_close","close"})invalid("closed",a,"ordinary");
 System.out.println("Workflow transitions passed: both categories, review rejection, progress, closure and illegal actions.");
 }
}
