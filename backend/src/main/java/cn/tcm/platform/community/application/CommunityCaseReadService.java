package cn.tcm.platform.community.application;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.domain.GovernanceTimePolicy;
import cn.tcm.platform.community.infrastructure.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service @Transactional(readOnly=true)
public class CommunityCaseReadService {
 private final ContentSupport sql;private final CommunityWorkflowRepository workflow;private final CommunityCaseLocks locks;private final GovernanceClock clock;private final CommunityGovernanceRepository reports;
 public CommunityCaseReadService(ContentSupport sql,CommunityWorkflowRepository workflow,CommunityCaseLocks locks,GovernanceClock clock,CommunityGovernanceRepository reports){this.sql=sql;this.workflow=workflow;this.locks=locks;this.clock=clock;this.reports=reports;}
 private static final String STANDING="(EXISTS(SELECT 1 FROM community_reports r WHERE r.case_id=c.id AND r.reporter_id=?) OR EXISTS(SELECT 1 FROM community_governance_decisions d WHERE d.case_id=c.id AND d.author_id=?))";
 private Map<String,Object> basic(Map<String,Object> c){boolean comment=c.get("comment_id")!=null;return map("id",sid(c.get("id")),"targetKind",comment?"COMMENT":"RESOURCE","targetId",sid(c.get(comment?"comment_id":"resource_id")),"observedRevisionId",sid(c.get(comment?"comment_revision_id":"resource_revision_id")),"status",c.get("status"),"lockVersion",c.get("lock_version"),"currentDecisionId",sid(c.get("current_decision_id")),"appealRounds",c.get("appeal_rounds"),"normalChainClosed",number(c.get("normal_chain_closed"))==1,"riskAssessment",c.get("risk_assessment"),"createdAt",utc(c.get("created_at")));}
 public PageResult<Map<String,Object>> mine(long actor,int page,int size){workflow.active(actor);int offset=PageResult.offset(page,size);long count=sql.count("SELECT COUNT(*) FROM community_governance_cases c WHERE "+STANDING,actor,actor);var rows=sql.db.queryForList("SELECT c.* FROM community_governance_cases c WHERE "+STANDING+" ORDER BY c.id DESC LIMIT ? OFFSET ?",actor,actor,size,offset);return new PageResult<>(page,size,count,rows.stream().map(this::basic).toList());}
 public Map<String,Object> own(long actor,long id,int page,int size){
  workflow.active(actor);if(sql.count("SELECT COUNT(*) FROM community_governance_cases c WHERE c.id=? AND "+STANDING,id,actor,actor)==0)throw new ApiException(404,"NOT_FOUND","案件不存在");
  var t=locks.locate(id);var c=workflow.caseRow(id,false);boolean author=t.author()==actor;var result=basic(c);result.put("isAuthor",author);
  if(author)result.put("target",reports.fixedTarget(c));
  Map<String,Object> d=c.get("current_decision_id")==null?null:workflow.decision(number(c.get("current_decision_id")));result.put("currentDecision",d==null?null:CommunityWorkflowRepository.decisionView(d,false));
  boolean allowed=author&&d!=null&&"HIDE".equals(d.get("action"))&&number(c.get("normal_chain_closed"))==0&&number(c.get("appeal_rounds"))<2&&!workflow.appealed(number(d.get("id")))&&workflow.pendingAppeals(id)==0;
  boolean inWindow=d!=null&&GovernanceTimePolicy.withinWindow(clock.now(),GovernanceClock.instant(d.get("appeal_deadline")));
  result.put("canAppeal",allowed&&inWindow);result.put("canLateIntake",allowed&&!inWindow);result.put("canCorrect",d!=null);
  result.put("decisions",workflow.history("community_governance_decisions",id,null,page,size,false));
  if(author){result.put("appeals",workflow.history("community_appeals",id,actor,page,size,false));result.put("lateIntakes",workflow.history("community_appeal_intake_requests",id,actor,page,size,false));}
  result.put("corrections",workflow.history("community_correction_requests",id,actor,page,size,false));return result;
 }
 public void authorizeInternal(long actor,long id){
  workflow.active(actor);if(workflow.permitted(actor,CommunityDecisionService.MANAGE))return;
  if(workflow.permitted(actor,CommunityDecisionService.APPEAL)&&sql.count("SELECT COUNT(*) FROM community_governance_cases c WHERE c.id=? AND (EXISTS(SELECT 1 FROM community_appeals a WHERE a.case_id=c.id AND a.status='PENDING') OR EXISTS(SELECT 1 FROM community_appeal_intake_requests a WHERE a.case_id=c.id AND a.status='PENDING'))",id)>0&&!workflow.conflicted(actor,id,locks.locate(id).author(),true))return;
  throw new ApiException(403,"FORBIDDEN","无本案处理权限或应当回避");
 }
 public Map<String,Object> enrich(long actor,long id,Map<String,Object> result,int page,int size){
  var c=workflow.caseRow(id,false);var t=locks.locate(id);result.putAll(basic(c));boolean independent=!workflow.conflicted(actor,id,t.author(),true),initial=!workflow.conflicted(actor,id,t.author(),false);boolean ordinary="ORDINARY".equals(c.get("risk_assessment"));boolean manage=workflow.permitted(actor,CommunityDecisionService.MANAGE);
  result.put("canDecide",manage&&"OPEN".equals(c.get("status"))&&(c.get("current_decision_id")==null?initial:independent&&ordinary)&&workflow.pendingAppeals(id)==0);
  result.put("canReviewAppeal",workflow.permitted(actor,CommunityDecisionService.APPEAL)&&independent&&ordinary);result.put("canReviewIntake",workflow.permitted(actor,CommunityDecisionService.APPEAL)&&independent);result.put("canReviewCorrection",manage&&independent&&ordinary);result.put("canRefer",manage&&(c.get("current_decision_id")==null?initial:independent)&&!"CLOSED".equals(c.get("status")));result.put("canRecuse",true);
  result.put("decisions",workflow.history("community_governance_decisions",id,null,page,size,true));result.put("appeals",workflow.history("community_appeals",id,null,page,size,true));result.put("lateIntakes",workflow.history("community_appeal_intake_requests",id,null,page,size,true));result.put("corrections",workflow.history("community_correction_requests",id,null,page,size,true));result.put("workflowEvents",workflow.history("community_governance_events",id,null,page,size,true));result.put("recusals",workflow.history("community_case_recusals",id,null,page,size,true));return result;
 }
}
