package cn.tcm.platform.community.application;

import cn.tcm.platform.messaging.application.Mentions;
import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.infrastructure.*;
import cn.tcm.platform.community.domain.CommunityRiskEvaluator;
import cn.tcm.platform.operations.infrastructure.NotificationRepository;
import org.springframework.stereotype.Service;
import java.time.Clock;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class CommunityRiskReviewService {
 public record DecisionInput(Integer lockVersion,Integer targetLockVersion,String outcome,String reason,Boolean conflictFree){}
 public record WithdrawInput(Integer lockVersion,Integer targetLockVersion,String reason){}
 private final ContentSupport sql;private final CommunityRiskLocks locks;private final CommunityRiskRepository risks;private final CommunityRiskPolicyRepository policies;private final CommunityRiskReadService reads;private final CommunityCommentRepository comments;private final CommunityGovernanceRepository cases;private final NotificationRepository notices;private final Clock clock;
 public CommunityRiskReviewService(ContentSupport sql,CommunityRiskLocks locks,CommunityRiskRepository risks,CommunityRiskPolicyRepository policies,CommunityRiskReadService reads,CommunityCommentRepository comments,CommunityGovernanceRepository cases,NotificationRepository notices,Clock clock){this.sql=sql;this.locks=locks;this.risks=risks;this.policies=policies;this.reads=reads;this.comments=comments;this.cases=cases;this.notices=notices;this.clock=clock;}
 public Map<String,Object> decide(long actor,long id,String key,DecisionInput input){String reason=reason(input.reason());if(!Set.of("RELEASE","RETURN","ACKNOWLEDGE","OPEN_CASE","RECUSE").contains(input.outcome()))throw ApiException.invalid("风险核查动作无效");
  return locks.command(actor,id,"RISK_REVIEW",key,input,true,locked->{var e=locked.evaluation();var t=locked.target();CommunityRiskLocks.version(e.get("lock_version"),input.lockVersion(),"风险任务");CommunityRiskLocks.version(locks.targetVersion(locked),input.targetLockVersion(),"目标版本");
   if(input.outcome().equals("RECUSE")){if(reads.recused(actor,e))throw ApiException.conflict("已记录本任务回避");risks.event(id,actor,"ACTOR_RECUSED",map("reason",reason));sql.db.update("UPDATE community_risk_evaluations SET lock_version=lock_version+1 WHERE id=?",id);return new CommunityWriteGuard.Result("RISK_REVIEW",id,200);}
   locks.eligible(actor,locked,input.conflictFree());String status;
   if(Set.of("RELEASE","RETURN").contains(input.outcome())){
    if(!Set.of("HELD","WAITING_PROFESSIONAL").contains(e.get("status")))throw ApiException.conflict("任务不处于候选待审状态");locks.candidate(locked);
    if(!e.get("review_class").equals("ORDINARY"))throw ApiException.conflict("医学或高敏感候选继续等待合格专业复核");
    if(input.outcome().equals("RELEASE")){var head=policies.head(true);if(!sid(e.get("policy_id")).equals(head.get("policyId")))throw ApiException.conflict("风险政策已变化，须先按当前政策重新检查");locks.publishable(locked);release(locked);status="RELEASED";}
    else{clearCandidate(locked,"REJECTED",actor);status="RETURNED";}
   }else{
    if(!e.get("status").equals("WARN_PENDING")||number(e.get("active"))!=1)throw ApiException.conflict("提示记录已经处理");
    if(input.outcome().equals("OPEN_CASE")){
     if(t.comment()==null){if(sql.count("SELECT COUNT(*) FROM content_revisions v JOIN community_revision_profiles p ON p.revision_id=v.id AND p.resource_id=v.resource_id WHERE v.resource_id=? AND v.id=? AND v.revision_state='APPROVED' AND p.release_method IN ('DIRECT','MANUAL_REVIEW')",t.resource(),t.revision())!=1)throw ApiException.conflict("该版本没有可处置的公开快照");}
     else if(sql.count("SELECT COUNT(*) FROM community_comment_revisions WHERE comment_id=? AND id=? AND revision_state='APPROVED' AND release_method IN ('DIRECT','MANUAL_REVIEW')",t.comment(),t.revision())!=1)throw ApiException.conflict("该评论版本没有可处置的公开快照");
     long caseId=cases.caseFor(t.comment()!=null,t.comment()==null?t.resource():t.comment(),t.revision());sql.db.update("UPDATE community_risk_evaluations SET case_id=? WHERE id=?",caseId,id);status="LINKED_CASE";
    }else status="NO_ACTION";
   }
   sql.db.update("UPDATE community_risk_evaluations SET status=?,lock_version=lock_version+1 WHERE id=?",status,id);resultEvent(id,actor,status,reason);sql.audit(actor,"COMMUNITY_RISK_REVIEW","COMMUNITY_RISK_EVALUATION",id);
   notices.send(t.author(),"risk:result:"+id,"COMMUNITY_RISK_RESULT","提交内容核查结果",reason,"/account/community/risks/"+id,t.resource(),clock.instant());return new CommunityWriteGuard.Result("RISK_REVIEW",id,200);
  },r->reads.detail(actor,r.id(),true));
 }
 public Map<String,Object> withdraw(long actor,long id,String key,WithdrawInput input){String reason=reason(input.reason());return locks.command(actor,id,"RISK_WITHDRAW",key,input,false,locked->{var e=locked.evaluation();CommunityRiskLocks.version(e.get("lock_version"),input.lockVersion(),"风险任务");CommunityRiskLocks.version(locks.targetVersion(locked),input.targetLockVersion(),"目标版本");if(!Set.of("HELD","WAITING_PROFESSIONAL").contains(e.get("status")))throw ApiException.conflict("候选已处理，不能撤回");locks.candidate(locked);clearCandidate(locked,"WITHDRAWN",actor);sql.db.update("UPDATE community_risk_evaluations SET status='WITHDRAWN',lock_version=lock_version+1 WHERE id=?",id);resultEvent(id,actor,"WITHDRAWN",reason);sql.audit(actor,"COMMUNITY_RISK_WITHDRAW","COMMUNITY_RISK_EVALUATION",id);return new CommunityWriteGuard.Result("RISK_WITHDRAW",id,200);},r->reads.detail(actor,r.id(),false));}
 public Map<String,Object> recheck(long actor,long id,String key,DecisionInput input){String reason=reason(input.reason());return locks.command(actor,id,"RISK_RECHECK",key,input,true,locked->{var e=locked.evaluation();var t=locked.target();CommunityRiskLocks.version(e.get("lock_version"),input.lockVersion(),"风险任务");CommunityRiskLocks.version(locks.targetVersion(locked),input.targetLockVersion(),"目标版本");locks.eligible(actor,locked,input.conflictFree());locks.candidate(locked);if(!Set.of("HELD","WAITING_PROFESSIONAL").contains(e.get("status")))throw ApiException.conflict("任务不处于待处理候选状态");
  var detail=reads.detail(actor,id,true);@SuppressWarnings("unchecked")var source=(Map<String,Object>)detail.get("target");String title=Objects.toString(source.get("title"),""),body=source.get("body").toString();var checked=risks.check(e.get("target_kind").toString(),title,body);
  if(checked.result().policyId()==number(e.get("policy_id")))throw ApiException.conflict("候选已经按当前政策检查，无需重复检查");String review=checked.result().reviewClass();if(e.get("review_class").equals("HIGH_SENSITIVITY")||e.get("review_class").equals("PROFESSIONAL")&&review.equals("ORDINARY"))review=e.get("review_class").toString();
  var result=new CommunityRiskEvaluator.Evaluation(checked.result().policyId(),checked.result().versionNo(),checked.result().disposition(),review,checked.result().matches(),checked.result().policySnapshot());var check=new CommunityRiskRepository.Check(result,checked.headVersion());sql.db.update("UPDATE community_risk_evaluations SET active=0,status='SUPERSEDED',lock_version=lock_version+1 WHERE id=?",id);
  Object prior=e.get(t.comment()==null?"base_resource_revision_id":"base_comment_revision_id");long next=risks.record(t.author(),actor,e.get("target_kind").toString(),t.comment()==null?t.resource():t.comment(),t.revision(),prior==null?null:number(prior),title,body,check,((Number)e.get("generation")).intValue()+1,id,review.equals("ORDINARY")?"HELD":"WAITING_PROFESSIONAL");resultEvent(id,actor,"POLICY_RECHECKED",reason);return new CommunityWriteGuard.Result("RISK_RECHECK",next,201);
 },r->reads.detail(actor,r.id(),true));}
 private void release(CommunityRiskLocks.Locked locked){var t=locked.target();if(t.comment()==null){sql.db.update("UPDATE content_revisions SET revision_state='APPROVED',approved_at=UTC_TIMESTAMP(3) WHERE resource_id=? AND id=?",t.resource(),t.revision());sql.db.update("UPDATE community_revision_profiles SET release_method='MANUAL_REVIEW' WHERE resource_id=? AND revision_id=?",t.resource(),t.revision());sql.db.update("UPDATE content_resources SET candidate_revision_id=NULL,published_revision_id=?,visibility_status='PUBLISHED',published_at=COALESCE(published_at,UTC_TIMESTAMP(3)),lock_version=lock_version+1 WHERE id=?",t.revision(),t.resource());sql.db.update("UPDATE community_post_profiles SET public_edited_at=CASE WHEN ? IS NULL THEN public_edited_at ELSE UTC_TIMESTAMP(3) END WHERE resource_id=?",locked.evaluation().get("base_resource_revision_id"),t.resource());
      Mentions.publish(sql,t.resource(),null,t.revision());}
  else{boolean first=sql.count("SELECT COUNT(*) FROM community_comments WHERE id=? AND public_floor=0",t.comment())==1;
      sql.db.update("UPDATE community_comment_revisions SET revision_state='APPROVED',release_method='MANUAL_REVIEW' WHERE comment_id=? AND id=?",t.comment(),t.revision());sql.db.update("UPDATE community_comments SET published_revision_id=?,candidate_revision_id=NULL,public_floor=1,lock_version=lock_version+1 WHERE id=?",t.revision(),t.comment());if(first)comments.notifyFirstPublication(t.comment());
      Mentions.publish(sql,t.resource(),t.comment(),t.revision());comments.refreshReplyTime(t.resource());}}
 private void clearCandidate(CommunityRiskLocks.Locked locked,String state,long actor){var t=locked.target();
 if(locked.post().type().equals("ARTICLE")){
  var tasks=sql.db.queryForList("SELECT id,status FROM review_tasks WHERE revision_id=? FOR UPDATE",t.revision());
  for(var task:tasks)if(Set.of("PENDING","CLAIMED").contains(task.get("status"))){sql.db.update("UPDATE review_tasks SET status='WITHDRAWN',lock_version=lock_version+1 WHERE id=?",task.get("id"));sql.db.update("INSERT INTO review_events(review_task_id,actor_id,action) VALUES(?,?,'WITHDRAW')",task.get("id"),actor);}
 }
if(t.comment()==null){sql.db.update("UPDATE content_revisions SET revision_state=? WHERE resource_id=? AND id=?",state,t.resource(),t.revision());sql.db.update("UPDATE content_resources SET candidate_revision_id=NULL,lock_version=lock_version+1 WHERE id=?",t.resource());}else{sql.db.update("UPDATE community_comment_revisions SET revision_state=? WHERE comment_id=? AND id=?",state,t.comment(),t.revision());sql.db.update("UPDATE community_comments SET candidate_revision_id=NULL,lock_version=lock_version+1 WHERE id=?",t.comment());}}
 private void resultEvent(long id,long actor,String type,String reason){sql.db.update("INSERT INTO community_risk_events(evaluation_id,actor_id,event_type,reason,payload) VALUES(?,?,?,?,JSON_OBJECT())",id,actor,type,reason);}
 private static String reason(String raw){if(raw==null||raw.indexOf(0)>=0||raw.strip().isEmpty()||CommunityTextValidator.chars(raw)>2000)throw ApiException.invalid("处理理由须为1至2000字符且无NUL");return raw.strip();}
}
