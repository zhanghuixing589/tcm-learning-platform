package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.community.api.CommunityWorkflowDtos.*;
import cn.tcm.platform.community.domain.GovernanceTimePolicy;
import cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository;
import org.springframework.stereotype.Service;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository.material;

@Service
public class CommunityAppealService {
 private static final String APPEALS="community_appeals",INTAKES="community_appeal_intake_requests";
 private final CommunityCaseLocks locks;private final CommunityWorkflowRepository repository;private final CommunityDecisionWriter writer;private final GovernanceClock clock;
 public CommunityAppealService(CommunityCaseLocks locks,CommunityWorkflowRepository repository,CommunityDecisionWriter writer,GovernanceClock clock){this.locks=locks;this.repository=repository;this.writer=writer;this.clock=clock;}
 private Map<String,Object> eligibleAuthor(long actor,CommunityCaseLocks.Target t,Map<String,Object> c,String decision){
  if(actor!=t.author())throw new ApiException(403,"FORBIDDEN","正式申诉仅限受处置作者，举报人可补证申请纠错");
  if(c.get("current_decision_id")==null||number(c.get("current_decision_id"))!=id(decision))throw ApiException.conflict("处理决定已变化，请重新核对");
  var d=repository.decision(id(decision));
  if(!"HIDE".equals(d.get("action"))||number(c.get("normal_chain_closed"))==1||number(c.get("appeal_rounds"))>=2||repository.appealed(id(decision)))throw ApiException.conflict("本决定已无常规申诉轮次，补充新证据请申请纠错");
  if(repository.pendingAppeals(t.id())>0)throw ApiException.conflict("已有待处理的正式申诉");return d;
 }
 public Map<String,Object> submit(long actor,long id,String key,RequestInput input,boolean late){
  String reason=material(input.reason(),5000,true),evidence=Objects.toString(material(input.evidence(),5000,false),"");
  return locks.command(actor,id,(late?"GOV_LATE:":"GOV_APPEAL:")+id,key,input,null,(t,c)->{
   CommunityCaseLocks.version(c,input.lockVersion());var d=eligibleAuthor(actor,t,c,input.decisionId());
   boolean inWindow=GovernanceTimePolicy.withinWindow(clock.now(),GovernanceClock.instant(d.get("appeal_deadline")));
   if(inWindow==late)throw ApiException.conflict(late?"当前仍在正式申诉窗口内":"已过申诉窗口，请提交逾期受理申请");
   long request;
   if(late){request=repository.createIntake(id,id(input.decisionId()),actor,reason,evidence,CommunitySourceHash.canonical(map("reason",reason,"evidence",evidence)),clock.now(),clock.reminder(clock.now()),clock.calendarSnapshot());repository.bump(id);}
   else {int round=((Number)c.get("appeal_rounds")).intValue()+1;request=repository.createAppeal(id,id(input.decisionId()),round,actor,reason,evidence,clock.now(),clock.reminder(clock.now()),clock.calendarSnapshot());repository.appealPending(id,round);}
   repository.event(id,actor,late?"LATE_INTAKE_REQUESTED":"APPEAL_SUBMITTED",null,id(input.decisionId()),late?null:request,late?request:null,null,map("priorCorrectionId",sid(c.get("reopened_correction_id"))),clock.now());
   writer.resultNotice(actor,id,t.resource(),(late?"gov:late-receipt:":"gov:appeal-receipt:")+request,
           late?"逾期受理申请已提交":"申诉已提交","可在处置记录查看进度。");
   repository.audit(actor,late?"GOVERNANCE_LATE_REQUEST":"GOVERNANCE_APPEAL","COMMUNITY_CASE",id);
   return new CommunityWriteGuard.Result(late?"GOV_INTAKE":"GOV_APPEAL",request,201);
  },r->repository.receipt(actor,r.kind(),r.id()));
 }
 public Map<String,Object> review(long actor,long appeal,String key,ReviewInput input){
  var located=repository.request(APPEALS,appeal,false);long id=number(located.get("case_id"));
  String summary=material(input.publicSummary(),500,true),reason=material(input.reasonText(),5000,true),policy=material(input.policyBasis(),2000,true),risk=material(input.riskReason(),2000,true);
  if(!Set.of("UPHELD","REVOKED","ADJUSTED").contains(input.outcome())||!Set.of("ORIGINAL_CONFIRMED","ORIGINAL_ERROR","NEW_EVIDENCE","POLICY_CHANGE").contains(input.basisCategory()))throw ApiException.invalid("申诉结果或依据类别无效");
  return locks.command(actor,id,"GOV_APPEAL_REVIEW:"+appeal,key,input,CommunityDecisionService.APPEAL,(t,c)->{
   CommunityCaseLocks.version(c,input.caseLockVersion());locks.eligible(actor,t,true,input.conflictFree());CommunityCaseLocks.ordinary(c);
   var request=repository.request(APPEALS,appeal,true);CommunityCaseLocks.requestVersion(request,input.lockVersion());
   if(!"PENDING".equals(request.get("status"))||!Objects.equals(c.get("current_decision_id"),request.get("decision_id")))throw ApiException.conflict("申诉或原决定状态已变化");
   var original=repository.decision(number(request.get("decision_id")));
   String action=input.outcome().equals("REVOKED")?"DISMISS_REPORT":input.outcome().equals("UPHELD")?(String)original.get("action"):input.adjustedAction();
   String scope=input.outcome().equals("REVOKED")?"NONE":input.outcome().equals("UPHELD")?(String)original.get("scope"):input.adjustedScope();
   var spec=CommunityDecisionWriter.spec(action,scope,(String)original.get("reason_code"),summary,reason,policy,risk);
   boolean closed=!input.outcome().equals("ADJUSTED")||number(request.get("round_no"))>=2;
   long decision=writer.append(actor,t,c,"APPEAL",spec,closed,map("appealId",sid(appeal),"outcome",input.outcome(),"basisCategory",input.basisCategory()));
   repository.resolveAppeal(appeal,actor,input.outcome(),summary,decision);
   repository.event(id,actor,"APPEAL_DECIDED",null,decision,appeal,null,null,map("outcome",input.outcome(),"basisCategory",input.basisCategory()),clock.now());
   return new CommunityWriteGuard.Result("GOV_DECISION",decision,201);
  },r->repository.receipt(actor,r.kind(),r.id()));
 }
 public Map<String,Object> reviewIntake(long actor,long intake,String key,IntakeReviewInput input){
  var located=repository.request(INTAKES,intake,false);long id=number(located.get("case_id"));
  String summary=material(input.publicSummary(),500,true),reason=material(input.reasonText(),5000,true);
  if(!Set.of("ACCEPTED","REJECTED").contains(input.outcome()))throw ApiException.invalid("逾期受理结论无效");
  return locks.command(actor,id,"GOV_INTAKE_REVIEW:"+intake,key,input,CommunityDecisionService.APPEAL,(t,c)->{
   CommunityCaseLocks.version(c,input.caseLockVersion());locks.eligible(actor,t,true,input.conflictFree());var request=repository.request(INTAKES,intake,true);CommunityCaseLocks.requestVersion(request,input.lockVersion());
   if(!"PENDING".equals(request.get("status")))throw ApiException.conflict("申请已处理");Long accepted=null;
   if(input.outcome().equals("ACCEPTED")){
    eligibleAuthor(number(request.get("applicant_id")),t,c,sid(request.get("decision_id")));
    int round=((Number)c.get("appeal_rounds")).intValue()+1;
    accepted=repository.createAppeal(id,number(request.get("decision_id")),round,t.author(),(String)request.get("reason"),(String)request.get("evidence"),clock.now(),clock.reminder(clock.now()),clock.calendarSnapshot());repository.appealPending(id,round);
   }else repository.bump(id);
   repository.resolveIntake(intake,actor,input.outcome(),summary,accepted);
   repository.event(id,actor,"LATE_INTAKE_DECIDED",null,number(request.get("decision_id")),accepted,intake,null,map("outcome",input.outcome(),"publicSummary",summary,"reasonText",reason),clock.now());
   repository.audit(actor,"GOVERNANCE_INTAKE_DECISION","COMMUNITY_INTAKE",intake);
   writer.resultNotice(t.author(),id,t.resource(),"gov:intake:"+intake+":result","逾期申请处理结果",summary);
   return new CommunityWriteGuard.Result("GOV_INTAKE",intake,200);
  },r->repository.receipt(actor,r.kind(),r.id()));
 }
}
