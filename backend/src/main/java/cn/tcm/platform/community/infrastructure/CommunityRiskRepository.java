package cn.tcm.platform.community.infrastructure;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.application.CommunitySourceHash;
import cn.tcm.platform.community.domain.*;
import org.springframework.stereotype.Repository;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Repository
public class CommunityRiskRepository {
 private final ContentSupport sql;private final CommunityRiskPolicyRepository policies;
 public CommunityRiskRepository(ContentSupport sql,CommunityRiskPolicyRepository policies){this.sql=sql;this.policies=policies;}
 public record Check(CommunityRiskEvaluator.Evaluation result,int headVersion){}
 /** Acquire after target locks. Activation never acquires target locks. */
 public Check check(String target,String title,String body){var head=policies.head(true);return new Check(CommunityRiskEvaluator.evaluate(policies.policy(id(head.get("policyId").toString())),target,title,body),((Number)head.get("lockVersion")).intValue());}
 public long record(long actor,String target,long identity,long revision,Long base,String title,String body,Check check){
  return record(actor,actor,target,identity,revision,base,title,body,check,1,null,null);
 }
 public long record(long author,long initiator,String target,long identity,long revision,Long base,String title,String body,Check check,int generation,Long previous,String state){
  var r=check.result();boolean comment=target.equals("COMMENT");String status=r.disposition().equals("HOLD")?(r.reviewClass().equals("ORDINARY")?"HELD":"WAITING_PROFESSIONAL"):r.disposition().equals("WARN")?"WARN_PENDING":"NO_ACTION";
  if(state!=null)status=state;
  long evaluation=sql.insert("INSERT INTO community_risk_evaluations(policy_id,policy_head_version,target_kind,resource_id,resource_revision_id,comment_id,comment_revision_id,base_resource_revision_id,base_comment_revision_id,submitted_by,disposition,review_class,status,content_sha256,policy_snapshot,result_snapshot,generation,supersedes_id) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",r.policyId(),check.headVersion(),target,comment?null:identity,comment?null:revision,comment?identity:null,comment?revision:null,comment?null:base,comment?base:null,author,r.disposition(),r.reviewClass(),status,CommunitySourceHash.canonical(map("title",title,"body",body)),CommunitySourceHash.json(r.policySnapshot()),CommunitySourceHash.json(map("disposition",r.disposition(),"reviewClass",r.reviewClass(),"matches",r.matches(),"professionallyVerified",false)),generation,previous);
  for(var hit:r.matches()){
   var rule=r.policySnapshot().path("rules");Object snapshot=null;for(var candidate:rule)if(hit.ruleId().equals(candidate.path("id").asText().strip())){snapshot=candidate;break;}
   if(snapshot==null)throw new IllegalStateException("Matched risk rule is missing from its policy snapshot");
   sql.db.update("INSERT INTO community_rule_hits(evaluation_id,rule_key,rule_snapshot,evidence_snapshot,action,excepted) VALUES(?,?,?,?,?,?)",evaluation,hit.ruleId(),CommunitySourceHash.json(snapshot),CommunitySourceHash.json(hit.evidence()),hit.action(),hit.excepted());
  }
  event(evaluation,initiator,"SUBMISSION_EVALUATED",map("status",status,"disposition",r.disposition()));sql.audit(initiator,"COMMUNITY_RISK_EVALUATED","COMMUNITY_RISK_EVALUATION",evaluation);return evaluation;
 }
 public Map<String,Object> get(long id,boolean lock){return sql.row("SELECT * FROM community_risk_evaluations WHERE id=?"+(lock?" FOR UPDATE":""),id);}
 public String submissionState(Map<String,Object> e){String status=e.get("status").toString();if(Set.of("HELD","WAITING_PROFESSIONAL","WITHDRAWN","RETURNED","SUPERSEDED").contains(status))return status;return e.get("disposition").equals("WARN")?"WARN":"PUBLISHED";}
 public void requireAuthor(long actor,Map<String,Object> e){if(number(e.get("submitted_by"))!=actor)throw ApiException.missing();if(sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)throw ApiException.unauthorized();sql.require(actor,"community:post");}
 public void holdPost(long resource,long revision,boolean edit){sql.db.update("UPDATE content_revisions SET revision_state='IN_REVIEW',approved_at=NULL,submitted_at=UTC_TIMESTAMP(3) WHERE id=? AND resource_id=?",revision,resource);sql.db.update("UPDATE community_revision_profiles SET release_method='NONE' WHERE resource_id=? AND revision_id=?",resource,revision);sql.db.update("UPDATE content_resources SET candidate_revision_id=?,lock_version=lock_version+? WHERE id=?",revision,edit?1:0,resource);}
 public void holdComment(long comment,long revision,boolean edit){sql.db.update("UPDATE community_comment_revisions SET revision_state='IN_REVIEW',release_method='NONE',submitted_at=UTC_TIMESTAMP(3) WHERE id=? AND comment_id=?",revision,comment);sql.db.update("UPDATE community_comments SET candidate_revision_id=?,public_floor=CASE WHEN published_revision_id IS NULL THEN 0 ELSE public_floor END,lock_version=lock_version+? WHERE id=?",revision,edit?1:0,comment);}
 public void event(long evaluation,long actor,String type,Object payload){sql.db.update("INSERT INTO community_risk_events(evaluation_id,actor_id,event_type,payload) VALUES(?,?,?,?)",evaluation,actor,type,CommunitySourceHash.json(payload));}
}
