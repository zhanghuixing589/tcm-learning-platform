package cn.tcm.platform.community.domain;

import cn.tcm.platform.common.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;

/** A literal hit is evidence for routing, never a medical or violation verdict. */
public final class CommunityRiskEvaluator {
 private CommunityRiskEvaluator(){}
 public record Evidence(String condition,String term,int start,int end){}
 public record Match(String ruleId,String theme,String field,String action,String reviewClass,String message,boolean excepted,List<Evidence> evidence){public Match{evidence=List.copyOf(evidence);}}
 public record Evaluation(long policyId,int versionNo,String disposition,String reviewClass,List<Match> matches,JsonNode policySnapshot){
  public Evaluation{matches=List.copyOf(matches);policySnapshot=policySnapshot.deepCopy();}
  @Override public JsonNode policySnapshot(){return policySnapshot.deepCopy();}
  public boolean professionallyVerified(){return false;}
 }
 public static Evaluation evaluate(CommunityRiskPolicy policy,String target,String title,String body){
  if(!CommunityRiskPolicy.TARGETS.contains(target))throw ApiException.invalid("风险检查对象无效");
  title=Objects.toString(title,"");body=Objects.toString(body,"");if(title.length()+body.length()>2000000||title.indexOf(0)>=0||body.indexOf(0)>=0)throw ApiException.invalid("风险检查文本含无效字符或超限");
  var matches=new ArrayList<Match>();String disposition="ALLOW",review="ORDINARY";
  for(var rule:policy.rules()){
   if(!rule.enabled()||!rule.targets().contains(target))continue;
   String source=switch(rule.field()){case "TITLE"->title;case "BODY"->body;default->title+"\n"+body;};
   var evidence=new ArrayList<Evidence>();boolean all=true;
   for(String term:rule.all()){var hit=find(source,term,"ALL");if(hit==null){all=false;break;}evidence.add(hit);}if(!all)continue;
   boolean any=rule.any().isEmpty();for(String term:rule.any()){var hit=find(source,term,"ANY");if(hit!=null){evidence.add(hit);any=true;}}if(!any)continue;
   boolean excepted=false;for(String term:rule.exceptions()){var hit=find(source,term,"EXCEPTION");if(hit!=null){evidence.add(hit);excepted=true;}}
   matches.add(new Match(rule.id(),rule.theme(),rule.field(),rule.action(),rule.reviewClass(),rule.message(),excepted,evidence));
   if(excepted)continue;
   if(rule.action().equals("HOLD")){disposition="HOLD";if(rank(rule.reviewClass())>rank(review))review=rule.reviewClass();}
   else if(!disposition.equals("HOLD"))disposition="WARN";
  }
  return new Evaluation(policy.id(),policy.version(),disposition,review,matches,policy.config());
 }
 private static int rank(String value){return switch(value){case "HIGH_SENSITIVITY"->2;case "PROFESSIONAL"->1;default->0;};}
 private static Evidence find(String source,String term,String condition){
  for(int i=0;i<=source.length()-term.length();i++){
   if(i>0&&Character.isLowSurrogate(source.charAt(i)))continue;
   if(source.regionMatches(true,i,term,0,term.length()))return new Evidence(condition,term,source.codePointCount(0,i),source.codePointCount(0,i+term.length()));
  }return null;
 }
}
