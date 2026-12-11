package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.community.api.CommunityWorkflowDtos.DecisionInput;
import cn.tcm.platform.community.domain.GovernanceTimePolicy;
import cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository;
import cn.tcm.platform.operations.infrastructure.NotificationRepository;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository.material;

/** Called only while the common case transaction and participant locks are held. */
@Component
public class CommunityDecisionWriter {
 public record Spec(String action,String scope,String reasonCode,String summary,String reason,String policy,String risk) {}
 private final CommunityWorkflowRepository repository;private final NotificationRepository notices;private final GovernanceClock clock;
 public CommunityDecisionWriter(CommunityWorkflowRepository repository,NotificationRepository notices,GovernanceClock clock){this.repository=repository;this.notices=notices;this.clock=clock;}
 public static Spec spec(DecisionInput input){
  if(!"ORDINARY".equals(input.riskAssessment()))throw ApiException.conflict("医学或高敏感案件须转专业或独立复核");
  return spec(input.action(),input.scope(),input.reasonCode(),input.publicSummary(),input.reasonText(),input.policyBasis(),input.riskReason());
 }
 public static Spec spec(String action,String scope,String reasonCode,String summary,String reason,String policy,String risk){
  if(action==null||scope==null||!Set.of("HIDE","DISMISS_REPORT").contains(action)||!((action.equals("HIDE")&&Set.of("VERSION","RESOURCE").contains(scope))||(action.equals("DISMISS_REPORT")&&"NONE".equals(scope))))throw ApiException.invalid("处理动作与作用域不匹配");
  String code=material(reasonCode,40,true);if(!code.matches("[A-Z0-9_]{1,40}"))throw ApiException.invalid("理由类别无效");
  return new Spec(action,scope,code,material(summary,500,true),material(reason,5000,true),material(policy,2000,true),material(risk,2000,true));
 }
 public long append(long actor,CommunityCaseLocks.Target target,Map<String,Object> c,String kind,Spec spec,boolean closeNormal,Object cause){
  if(spec.action().equals("HIDE")&&target.comment()==null&&repository.hasSourceReuse(target.resource(),target.revision(),spec.scope()))throw ApiException.conflict("存在固定版本来源复用，须先完成独立来源影响复核");
  Instant now=clock.now();Long previous=c.get("current_decision_id")==null?null:number(c.get("current_decision_id"));
  boolean closed=closeNormal||number(c.get("normal_chain_closed"))==1;
  long decision=repository.recordDecision(target.id(),previous,actor,target.author(),kind,spec.action(),spec.scope(),spec.reasonCode(),spec.summary(),spec.reason(),spec.policy(),spec.risk(),now);
  repository.projection(c,decision,spec.action(),spec.scope(),now);
  String action=spec.action().equals("HIDE")?"HIDE":previous!=null&&"HIDE".equals(repository.decision(previous).get("action"))?"RESTORE":"DISMISS_REPORT";
  repository.actionHistory(c,decision,actor,action,spec.reason(),now);
  repository.finishDecision(target.id(),decision,closed?"CLOSED":"DECIDED",closed);
  repository.resolveReports(target.id(),spec.action().equals("HIDE"));
  var notice=notices.send(target.author(),"gov:decision:"+decision+":author","COMMUNITY_DECISION","社区内容处理结果",spec.summary(),path(target.id()),target.resource(),now);
  Instant deadline=spec.action().equals("HIDE")&&!closed&&number(c.get("appeal_rounds"))<2?GovernanceTimePolicy.appealDeadline(GovernanceClock.instant(notice.get("created_at"))):null;
  repository.attachNotice(decision,number(notice.get("id")),deadline);
  for(long reporter:repository.reporters(target.id()))if(reporter!=target.author())notices.send(reporter,"gov:decision:"+decision+":reporter","COMMUNITY_REPORT_RESULT","举报处理结果",spec.summary(),path(target.id()),target.resource(),now);
  repository.event(target.id(),actor,"CASE_DECIDED",null,decision,null,null,null,map("kind",kind,"action",spec.action(),"scope",spec.scope(),"previousDecisionId",sid(previous),"basis",cause),now);
  repository.audit(actor,"GOVERNANCE_DECISION","COMMUNITY_DECISION",decision);return decision;
 }
 public void resultNotice(long actor,long caseId,long resource,String key,String title,String summary){notices.send(actor,key,"COMMUNITY_WORKFLOW",title,summary,path(caseId),resource,clock.now());}
 public static String path(long id){return "/account/community/cases/"+id;}
}
