package com.ruoyi.system.service;
public class FireWorkflowTransitionsTest {
 static void equal(String e,String a){if(!e.equals(a))throw new AssertionError(e+" != "+a);}
 static void invalid(String s,String a,String c){try{FireWorkflowTransitions.next(s,a,c);throw new AssertionError("Illegal action accepted");}catch(IllegalArgumentException expected){}}
 public static void main(String[] args){
 for(String c:new String[]{"ordinary","elevated"}){equal("closure_review",FireWorkflowTransitions.next("intake","submit",c));equal("closed",FireWorkflowTransitions.next("closure_review","close",c));equal("intake",FireWorkflowTransitions.next("closure_review","reject",c));}
 invalid("intake","close","ordinary");invalid("intake","submit","bad");invalid("closed","submit","ordinary");invalid("closure_review","submit","ordinary");invalid("duty_review","approve","ordinary");
 System.out.println("PASS two-step routes, rejection and invalid transitions");
 }
}
