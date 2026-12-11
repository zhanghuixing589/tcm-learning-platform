package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.community.api.CommunityWorkflowDtos.*;
import cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository;
import org.springframework.stereotype.Service;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository.material;

@Service
public class CommunityDecisionService {
 public static final String MANAGE="community:case:manage",APPEAL="community:appeal:review";
 private final CommunityCaseLocks locks;private final CommunityWorkflowRepository repository;private final CommunityDecisionWriter writer;private final GovernanceClock clock;
 public CommunityDecisionService(CommunityCaseLocks locks,CommunityWorkflowRepository repository,CommunityDecisionWriter writer,GovernanceClock clock){this.locks=locks;this.repository=repository;this.writer=writer;this.clock=clock;}
 public Map<String,Object> decide(long actor,long id,String key,DecisionInput input){
  var spec=CommunityDecisionWriter.spec(input);
  return locks.command(actor,id,"GOV_DECIDE:"+id,key,input,MANAGE,(target,c)->{
   CommunityCaseLocks.version(c,input.lockVersion());boolean correction=c.get("current_decision_id")!=null;
   locks.eligible(actor,target,correction,input.conflictFree());
   if(!"OPEN".equals(c.get("status"))||repository.pendingAppeals(id)>0)throw ApiException.conflict("案件不处于可决定状态");
   Long correctionId=c.get("reopened_correction_id")==null?null:number(c.get("reopened_correction_id"));
   if(correction){CommunityCaseLocks.ordinary(c);if(correctionId==null)throw ApiException.conflict("已有决定须经正式申诉或纠错受理后处理");var request=repository.request("community_correction_requests",correctionId,true);if(!"ACCEPTED".equals(request.get("status")))throw ApiException.conflict("纠错重审状态已变化");}
   long decision=writer.append(actor,target,c,correction?"CORRECTION":"INITIAL",spec,false,map("riskAssessment",input.riskAssessment(),"correctionId",sid(correctionId)));
   if(correctionId!=null)repository.finishCorrection(correctionId,decision);
   return new CommunityWriteGuard.Result("GOV_DECISION",decision,201);
  },r->repository.receipt(actor,r.kind(),r.id()));
 }
 public Map<String,Object> refer(long actor,long id,String key,ReferralInput input){
  String reason=material(input.reason(),2000,true);if(!Set.of("PROFESSIONAL_REQUIRED","HIGH_SENSITIVITY").contains(input.riskAssessment()))throw ApiException.invalid("复核风险类别无效");
  return locks.command(actor,id,"GOV_REFER:"+id,key,input,MANAGE,(target,c)->{
   CommunityCaseLocks.version(c,input.lockVersion());locks.eligible(actor,target,c.get("current_decision_id")!=null,true);
   if("CLOSED".equals(c.get("status")))throw ApiException.conflict("已终结案件须先受理纠错申请");
   repository.refer(id,input.riskAssessment(),reason);repository.event(id,actor,"PROFESSIONAL_REQUIRED",null,null,null,null,null,map("riskAssessment",input.riskAssessment(),"reason",reason),clock.now());
   repository.audit(actor,"GOVERNANCE_REFERRAL","COMMUNITY_CASE",id);return new CommunityWriteGuard.Result("GOV_CASE",id,200);
  },r->repository.receipt(actor,r.kind(),r.id()));
 }
 public Map<String,Object> recuse(long actor,long id,String key,RecusalInput input){
  String reason=material(input.reason(),2000,true);
  return locks.command(actor,id,"GOV_RECUSE:"+id,key,input,null,(target,c)->{
   if(!repository.permitted(actor,MANAGE)&&!repository.permitted(actor,APPEAL))throw new ApiException(403,"FORBIDDEN","没有案件处理权限");
   CommunityCaseLocks.version(c,input.lockVersion());repository.recuse(id,actor,reason,clock.now());repository.bump(id);repository.event(id,actor,"ACTOR_RECUSED",null,null,null,null,null,map("reason",reason),clock.now());repository.audit(actor,"GOVERNANCE_RECUSAL","COMMUNITY_CASE",id);
   return new CommunityWriteGuard.Result("GOV_CASE",id,200);
  },r->{if(!repository.permitted(actor,MANAGE)&&!repository.permitted(actor,APPEAL))throw new ApiException(403,"FORBIDDEN","案件权限已撤销");return repository.receipt(actor,r.kind(),r.id());});
 }
}
