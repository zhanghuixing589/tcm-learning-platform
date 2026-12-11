package cn.tcm.platform.community.application;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.infrastructure.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.application.GovernanceClock.*;
import static cn.tcm.platform.community.infrastructure.CommunityCircleRepository.nullableNumber;

@Service
public class CommunityCircleApplications {
 public record Input(String name,String description,String rulesText,String theme,Boolean requiresSpecialReview,Integer lockVersion){}
 public record Decision(Integer lockVersion,String decision,String reason,Boolean conflictFree){}
 private final ContentSupport sql;private final CommunityCircleRepository circles;private final CommunityCircleService service;private final CommunityRiskRepository risks;private final CommunityWriteGuard writes;private final Clock clock;private final cn.tcm.platform.operations.infrastructure.NotificationRepository notices;
 public CommunityCircleApplications(ContentSupport sql,CommunityCircleRepository circles,CommunityCircleService service,CommunityRiskRepository risks,CommunityWriteGuard writes,Clock clock,cn.tcm.platform.operations.infrastructure.NotificationRepository notices){this.sql=sql;this.circles=circles;this.service=service;this.risks=risks;this.writes=writes;this.clock=clock;this.notices=notices;}
 private static String text(String value,int max,boolean required){String v=Objects.toString(value,"").strip();if((required&&v.isBlank())||v.codePointCount(0,v.length())>max||v.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\t'))throw ApiException.invalid("圈子资料为空、超长或含无效字符");return v;}
 public static String normalized(String name){return Normalizer.normalize(name,Normalizer.Form.NFKC).replaceAll("[\\p{Z}\\s]+"," ").strip().toLowerCase(Locale.ROOT);}
 private Map<String,Object> payload(Input in){String name=text(in.name(),64,true);String key=normalized(name);if(key.isBlank()||key.codePointCount(0,key.length())>128||key.codePoints().anyMatch(c->Character.getType(c)==Character.FORMAT||Character.isISOControl(c)))throw ApiException.invalid("圈名格式无效");return map("name",name,"description",text(in.description(),500,false),"rulesText",text(in.rulesText(),4000,false),"theme",text(in.theme(),1000,true),"requiresSpecialReview",Boolean.TRUE.equals(in.requiresSpecialReview()));}
 public Map<String,Object> submit(long actor,String key,Long target,Input in){var data=payload(in);return writes.executeLocked(actor,List.of(),"CIRCLE_APPLY:"+Objects.toString(target,"NEW"),key,CommunitySourceHash.canonical(map("payload",data,"lockVersion",in.lockVersion())),null,()->sql.require(actor,"community:post"),gate->{
  if(target!=null){var c=circles.row(target,true);circles.writable(target);if(!Objects.equals(nullableNumber(c.get("owner_id")),actor))throw new ApiException(403,"FORBIDDEN","仅当前圈主可提交资料变更");version(c,in.lockVersion());}
  var policy=circles.current();var eligibility=service.eligibility(actor,policy);if(target==null)service.requireEligible(eligibility);
  var check=risks.check("SECTION_APPLICATION",data.get("name").toString(),data.get("description")+"\n"+data.get("rulesText")+"\n"+data.get("theme"));var result=check.result();
  boolean special=Boolean.TRUE.equals(in.requiresSpecialReview())||result.matches().stream().anyMatch(m->!m.excepted()&&!m.reviewClass().equals("ORDINARY"));String review=special?"HIGH_SENSITIVITY":"ORDINARY",status=special?"WAITING_PROFESSIONAL":"PENDING";
  var risk=map("policyId",sid(result.policyId()),"headVersion",check.headVersion(),"policy",result.policySnapshot(),"matches",result.matches(),"disposition",result.disposition(),"professionallyVerified",false);
  long app=sql.insert("INSERT INTO community_circle_applications(applicant_id,circle_id,kind,target_version,payload,eligibility_snapshot,risk_snapshot,review_class,status) VALUES(?,?,?,?,?,?,?,?,?)",actor,target,target==null?"CREATE":"PROFILE",in.lockVersion(),CommunitySourceHash.json(data),CommunitySourceHash.json(eligibility),CommunitySourceHash.json(risk),review,status);
  circles.event(target,app,actor,"APPLICATION_SUBMITTED","circle-application:"+app,map("status",status));
  if(target==null&&!special&&!result.disposition().equals("HOLD")){long circle=create(actor,data,policy.id());sql.db.update("UPDATE community_circle_applications SET circle_id=?,status='APPROVED',decided_at=? WHERE id=?",circle,utc(clock.instant()),app);circles.event(circle,app,actor,"CIRCLE_CREATED","circle-created:"+circle,Map.of("policyId",sid(policy.id())));notice(actor,app,"专题圈已创建，进入观察期");}
  return new CommunityWriteGuard.Result("CIRCLE_APPLICATION",app,201);
 },r->circles.application(actor,r.id(),false));}
 private long create(long actor,Map<String,Object> p,long policy){
  try{long id=sql.insert("INSERT INTO community_circles(name,normalized_name,description,rules_text,theme,creator_id,owner_id,policy_id,observation_started_at,deadline) VALUES(?,?,?,?,?,?,?,?,?,?)",p.get("name"),normalized(p.get("name").toString()),p.get("description"),p.get("rulesText"),p.get("theme"),actor,actor,policy,utc(clock.instant()),utc(clock.instant().plus(Duration.ofDays(circles.policy(policy).observationDays()))));sql.db.update("INSERT INTO community_circle_members(circle_id,user_id,state) VALUES(?,?,'JOINED')",id,actor);return id;}catch(DuplicateKeyException e){throw new ApiException(409,"CIRCLE_NAME_CONFLICT","已有同名专题圈，请搜索现有圈子");}
 }
 public Map<String,Object> decide(long actor,long app,String key,Decision in){var located=sql.row("SELECT applicant_id FROM community_circle_applications WHERE id=?",app);long owner=number(located.get("applicant_id"));return writes.executeLocked(actor,List.of(owner),"CIRCLE_DECIDE:"+app,key,CommunitySourceHash.canonical(in),null,()->sql.require(actor,CommunityCircleRepository.GOVERN),gate->{
  // Circle precedes application lock, matching profile submissions and lifecycle evaluation.
  var initial=sql.row("SELECT * FROM community_circle_applications WHERE id=?",app);Long target=nullableNumber(initial.get("circle_id"));var circle=target==null?null:circles.row(target,true);
  var a=sql.row("SELECT * FROM community_circle_applications WHERE id=? FOR UPDATE",app);version(a,in.lockVersion());if(actor==owner||Boolean.FALSE.equals(in.conflictFree()))throw new ApiException(403,"CIRCLE_RECUSAL_REQUIRED","本人申请或存在利益冲突，须回避");if(in.conflictFree()==null)throw ApiException.invalid("须明确确认不存在利益冲突");if(!Set.of("PENDING","WAITING_PROFESSIONAL").contains(a.get("status")))throw ApiException.conflict("申请已处理");String reason=text(in.reason(),2000,true);if(!Set.of("APPROVED","REJECTED").contains(Objects.toString(in.decision(),"")))throw ApiException.invalid("请选择批准或退回");
  if(!a.get("review_class").equals("ORDINARY")||a.get("status").equals("WAITING_PROFESSIONAL"))throw ApiException.conflict("本申请仍需专业或独立复核，不能普通处理");circles.active(owner);sql.require(owner,"community:post");
  if(in.decision().equals("APPROVED")){
   var node=circles.tree(a.get("payload"));Map<String,Object> p=Map.of("name",node.path("name").asText(),"description",node.path("description").asText(),"rulesText",node.path("rulesText").asText(),"theme",node.path("theme").asText());
   // Explicit decision is against frozen risk evidence; a changed active G3 policy requires a new submission.
   var check=risks.check("SECTION_APPLICATION",p.get("name").toString(),p.get("description")+"\n"+p.get("rulesText")+"\n"+p.get("theme"));var old=circles.tree(a.get("risk_snapshot"));if(!sid(check.result().policyId()).equals(old.path("policyId").asText())||check.headVersion()!=old.path("headVersion").asInt())throw ApiException.conflict("风险政策已变更，请撤回并提交新申请后核对");
   if(a.get("kind").equals("CREATE")){var policy=circles.current();var e=service.eligibility(owner,policy);service.requireEligible(e);target=create(owner,p,policy.id());circles.event(target,app,actor,"ELIGIBILITY_RECHECKED","circle-approved-eligibility:"+app,e);}
   else{circles.writable(target);if(!Objects.equals(nullableNumber(circle.get("owner_id")),owner))throw ApiException.conflict("圈主已变化");version(circle,((Number)a.get("target_version")).intValue());try{sql.db.update("UPDATE community_circles SET name=?,normalized_name=?,description=?,rules_text=?,theme=?,lock_version=lock_version+1 WHERE id=?",p.get("name"),normalized(p.get("name").toString()),p.get("description"),p.get("rulesText"),p.get("theme"),target);}catch(DuplicateKeyException e){throw new ApiException(409,"CIRCLE_NAME_CONFLICT","已有同名专题圈");}}
  }
  sql.db.update("UPDATE community_circle_applications SET status=?,circle_id=?,reviewer_id=?,reason=?,decided_at=?,lock_version=lock_version+1 WHERE id=?",in.decision(),target,actor,reason,utc(clock.instant()),app);circles.event(target,app,actor,"APPLICATION_DECIDED","circle-decided:"+app,map("decision",in.decision(),"reason",reason));notice(owner,app,"专题圈申请已处理："+in.decision());return new CommunityWriteGuard.Result("CIRCLE_APPLICATION",app,200);
 },r->circles.application(actor,r.id(),true));}
 public Map<String,Object> withdraw(long actor,long app,String key,Integer expected){return writes.executeLocked(actor,List.of(),"CIRCLE_WITHDRAW:"+app,key,CommunitySourceHash.canonical(map("lockVersion",expected)),null,()->circles.active(actor),gate->{var a=sql.row("SELECT * FROM community_circle_applications WHERE id=? FOR UPDATE",app);if(number(a.get("applicant_id"))!=actor)throw ApiException.missing();version(a,expected);if(!Set.of("PENDING","WAITING_PROFESSIONAL").contains(a.get("status")))throw ApiException.conflict("当前申请不能撤回");sql.db.update("UPDATE community_circle_applications SET status='WITHDRAWN',lock_version=lock_version+1 WHERE id=?",app);circles.event(nullableNumber(a.get("circle_id")),app,actor,"APPLICATION_WITHDRAWN","circle-withdrawn:"+app,Map.of());return new CommunityWriteGuard.Result("CIRCLE_APPLICATION",app,200);},r->circles.application(actor,r.id(),false));}
 private void notice(long owner,long app,String title){notices.send(owner,"circle-application:"+app,"CIRCLE_APPLICATION",title,"请在我的专题圈申请查看固定资料和处理结果。","/account/community/circle-applications",null,clock.instant());}
 static void version(Map<String,Object> row,Integer expected){if(expected==null||expected<0||number(row.get("lock_version"))!=expected)throw ApiException.conflict("状态已变化，请保留输入并刷新后核对");}
}
