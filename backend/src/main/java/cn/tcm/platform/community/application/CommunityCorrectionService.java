package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.community.api.CommunityWorkflowDtos.*;
import cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository;
import org.springframework.stereotype.Service;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository.material;

@Service
public class CommunityCorrectionService {
 private static final String TABLE="community_correction_requests";
 private final CommunityCaseLocks locks;private final CommunityWorkflowRepository repository;private final CommunityDecisionWriter writer;private final GovernanceClock clock;
 public CommunityCorrectionService(CommunityCaseLocks locks,CommunityWorkflowRepository repository,CommunityDecisionWriter writer,GovernanceClock clock){this.locks=locks;this.repository=repository;this.writer=writer;this.clock=clock;}
 private long create(long actor,long id,Long report,String reason,String evidence){
  String hash=CommunitySourceHash.canonical(map("reason",reason,"evidence",evidence));
  long request=repository.createCorrection(id,actor,report,reason,evidence,hash,clock.now(),clock.reminder(clock.now()),clock.calendarSnapshot());repository.bump(id);
  Long decision=number(repository.caseRow(id,false).get("current_decision_id"));
  repository.event(id,actor,"CORRECTION_REQUESTED",null,decision,null,null,request,map("reportId",sid(report)),clock.now());repository.audit(actor,"GOVERNANCE_CORRECTION_REQUEST","COMMUNITY_CORRECTION",request);return request;
 }
 public Map<String,Object> submit(long actor,long id,String key,RequestInput input){
  String reason=material(input.reason(),5000,true),evidence=material(input.evidence(),5000,true);
  return locks.command(actor,id,"GOV_CORRECTION:"+id,key,input,null,(t,c)->{
   CommunityCaseLocks.version(c,input.lockVersion());if(actor!=t.author()&&!repository.reported(actor,id))throw new ApiException(403,"FORBIDDEN","只能对本人相关案件补证");
   if(c.get("current_decision_id")==null||number(c.get("current_decision_id"))!=id(input.decisionId()))throw ApiException.conflict("原处理决定已变化，请核对后申请纠错");
   long correction=create(actor,id,null,reason,evidence);
   writer.resultNotice(actor,id,t.resource(),"gov:correction-receipt:"+correction,"补证纠错申请已提交","可在处置记录查看进度。");
   return new CommunityWriteGuard.Result("GOV_CORRECTION",correction,201);
  },r->repository.receipt(actor,r.kind(),r.id()));
 }
 /** Already inside G1's participant, target and case locks. A closed-version report never starts a new case. */
 public void receivedAfterDecision(long actor,long id,long report,String reason,String evidence){
  if(repository.caseRow(id,false).get("current_decision_id")!=null){String text=material(evidence,2000,true);create(actor,id,report,"举报补证："+reason,text);}
 }
 public Map<String,Object> review(long actor,long correction,String key,CorrectionReviewInput input){
  var located=repository.request(TABLE,correction,false);long id=number(located.get("case_id"));
  String summary=material(input.publicSummary(),500,true),reason=material(input.reasonText(),5000,true);
  if(!Set.of("REOPEN","REJECTED").contains(input.outcome()))throw ApiException.invalid("纠错受理结论无效");
  return locks.command(actor,id,"GOV_CORRECTION_REVIEW:"+correction,key,input,CommunityDecisionService.MANAGE,(t,c)->{
   CommunityCaseLocks.version(c,input.caseLockVersion());locks.eligible(actor,t,true,input.conflictFree());CommunityCaseLocks.ordinary(c);
   var request=repository.request(TABLE,correction,true);CommunityCaseLocks.requestVersion(request,input.lockVersion());
   if(!Set.of("PENDING","DEFERRED").contains((String)request.get("status")))throw ApiException.conflict("纠错申请已处理");
   if(input.outcome().equals("REOPEN")){
    if(repository.pendingAppeals(id)>0||c.get("reopened_correction_id")!=null)throw ApiException.conflict("已有进行中的申诉或纠错重审，材料继续保留待处理");
    repository.reviewCorrection(correction,actor,"ACCEPTED",summary);repository.reopen(id,correction);
   }else{repository.reviewCorrection(correction,actor,"REJECTED",summary);repository.bump(id);}
   repository.event(id,actor,"CORRECTION_REVIEWED",null,null,null,null,correction,map("outcome",input.outcome(),"publicSummary",summary,"reasonText",reason),clock.now());
   repository.audit(actor,"GOVERNANCE_CORRECTION_REVIEW","COMMUNITY_CORRECTION",correction);
   writer.resultNotice(number(request.get("applicant_id")),id,t.resource(),"gov:correction:"+correction+":review:"+input.lockVersion(),"补证纠错申请结果",summary);
   return new CommunityWriteGuard.Result("GOV_CORRECTION",correction,200);
  },r->repository.receipt(actor,r.kind(),r.id()));
 }
}
