package cn.tcm.platform.community.infrastructure;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.application.GovernanceClock;
import cn.tcm.platform.community.application.CommunitySourceHash;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

/** Workflow persistence only. State transitions and authorization belong to application services. */
@Repository
public class CommunityWorkflowRepository {
 private final ContentSupport sql;
 private static final Set<String> REQUESTS=Set.of("community_appeals","community_appeal_intake_requests","community_correction_requests");
 public CommunityWorkflowRepository(ContentSupport sql){this.sql=sql;}
 public static String material(String value,int max,boolean required){if(value!=null&&value.indexOf(0)>=0)throw ApiException.invalid("材料包含无效字符");return text(value,max,required);}
 public Map<String,Object> caseRow(long id,boolean lock){return sql.row("SELECT * FROM community_governance_cases WHERE id=?"+(lock?" FOR UPDATE":""),id);}
 public Map<String,Object> decision(long id){return sql.row("SELECT * FROM community_governance_decisions WHERE id=?",id);}
 private static String requestColumns(String table){return "r.*"+(table.equals("community_correction_requests")?",(SELECT e.decision_id FROM community_governance_events e WHERE e.case_id=r.case_id AND e.correction_id=r.id AND e.event_type='CORRECTION_REQUESTED' ORDER BY e.id LIMIT 1) decision_id":"");}
 public Map<String,Object> request(String table,long id,boolean lock){if(!REQUESTS.contains(table))throw new IllegalArgumentException("Unknown workflow table");return sql.row("SELECT "+requestColumns(table)+" FROM "+table+" r WHERE r.id=?"+(lock?" FOR UPDATE":""),id);}
 public List<Long> participants(long id){
  return sql.db.queryForList("SELECT reporter_id FROM community_reports WHERE case_id=? UNION SELECT actor_id FROM community_governance_decisions WHERE case_id=? UNION SELECT applicant_id FROM community_appeals WHERE case_id=? UNION SELECT applicant_id FROM community_appeal_intake_requests WHERE case_id=? UNION SELECT applicant_id FROM community_correction_requests WHERE case_id=?",Long.class,id,id,id,id,id);
 }
 public boolean reported(long user,long id){return sql.count("SELECT COUNT(*) FROM community_reports WHERE case_id=? AND reporter_id=?",id,user)>0;}
 public void lockParticipants(Collection<Long> users){for(long user:new TreeSet<>(users))sql.row("SELECT id FROM sys_users WHERE id=? FOR UPDATE",user);}
 public boolean conflicted(long user,long id,long author,boolean independent){
  return user==author||reported(user,id)||sql.count("SELECT COUNT(*) FROM community_case_recusals WHERE case_id=? AND user_id=?",id,user)>0
   ||(independent&&sql.count("SELECT COUNT(*) FROM community_governance_decisions WHERE case_id=? AND actor_id=?",id,user)>0);
 }
 public boolean permitted(long actor,String permission){return sql.has(actor,permission);}
 public void require(long actor,String permission){sql.require(actor,permission);}
 public void active(long actor){if(sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)throw ApiException.unauthorized();}
 public long pendingAppeals(long id){return sql.count("SELECT COUNT(*) FROM community_appeals WHERE case_id=? AND status='PENDING'",id);}
 public boolean appealed(long decision){return sql.count("SELECT COUNT(*) FROM community_appeals WHERE decision_id=?",decision)>0;}
 public long recordDecision(long id,Long previous,long actor,long author,String kind,String action,String scope,String reasonCode,
  String summary,String reason,String policy,String riskReason,Instant now){
  int sequence=previous==null?1:((Number)decision(previous).get("sequence_no")).intValue()+1;
  return sql.insert("INSERT INTO community_governance_decisions(case_id,sequence_no,previous_decision_id,actor_id,author_id,decision_kind,action,scope,reason_code,public_summary,reason_text,policy_basis,risk_reason,conflict_free,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,1,?)",id,sequence,previous,actor,author,kind,action,scope,reasonCode,summary,reason,policy,riskReason,GovernanceClock.utc(now));
 }
 public void attachNotice(long id,long notice,Instant deadline){sql.db.update("UPDATE community_governance_decisions SET author_notification_id=?,appeal_deadline=? WHERE id=? AND author_notification_id IS NULL",notice,GovernanceClock.utc(deadline),id);}
 public void finishDecision(long id,long decision,String status,boolean closed){sql.db.update("UPDATE community_governance_cases SET current_decision_id=?,status=?,normal_chain_closed=?,risk_assessment='ORDINARY',lock_version=lock_version+1 WHERE id=?",decision,status,closed,id);}
 public void projection(Map<String,Object> c,long decision,String action,String scope,Instant now){
  long id=number(c.get("id"));sql.db.update("UPDATE community_content_restrictions SET active=0 WHERE case_id=? AND active=1",id);
  if(action.equals("HIDE"))sql.insert("INSERT INTO community_content_restrictions(case_id,decision_id,resource_id,resource_revision_id,comment_id,comment_revision_id,scope,created_at) VALUES(?,?,?,?,?,?,?,?)",id,decision,c.get("resource_id"),c.get("resource_revision_id"),c.get("comment_id"),c.get("comment_revision_id"),scope,GovernanceClock.utc(now));
 }
 public void actionHistory(Map<String,Object> c,long decision,long actor,String action,String reason,Instant now){sql.db.update("INSERT INTO community_moderation_actions(case_id,decision_id,resource_id,comment_id,actor_id,action,reason,created_at) VALUES(?,?,?,?,?,?,?,?)",c.get("id"),decision,c.get("resource_id"),c.get("comment_id"),actor,action,reason,GovernanceClock.utc(now));}
 public void event(long id,Long actor,String type,String key,Long decision,Long appeal,Long intake,Long correction,Object payload,Instant now){
  sql.db.update("INSERT INTO community_governance_events(case_id,actor_id,event_type,event_key,decision_id,appeal_id,intake_id,correction_id,payload,created_at) VALUES(?,?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id",id,actor,type,key,decision,appeal,intake,correction,CommunitySourceHash.json(payload),GovernanceClock.utc(now));
 }
 public void audit(long actor,String action,String kind,long id){sql.audit(actor,action,kind,id);}
 public List<Long> reporters(long id){return sql.db.queryForList("SELECT DISTINCT reporter_id FROM community_reports WHERE case_id=?",Long.class,id);}
 public void resolveReports(long id,boolean hidden){sql.db.update("UPDATE community_reports SET status=?,lock_version=lock_version+1 WHERE case_id=?",hidden?"RESOLVED":"REJECTED",id);}
 public boolean hasSourceReuse(long resource,long revision,String scope){return sql.count("SELECT COUNT(*) FROM source_documents s JOIN content_revisions v ON v.id=s.origin_revision_id WHERE v.resource_id=? AND (?='RESOURCE' OR v.id=?)",resource,scope,revision)>0;}
 public long createAppeal(long id,long decision,int round,long author,String reason,String evidence,Instant now,Instant due,String calendar){return sql.insert("INSERT INTO community_appeals(case_id,decision_id,round_no,applicant_id,reason,evidence,created_at,review_due_at,calendar_snapshot) VALUES(?,?,?,?,?,?,?,?,?)",id,decision,round,author,reason,evidence,GovernanceClock.utc(now),GovernanceClock.utc(due),calendar);}
 public void appealPending(long id,int round){
  var c=caseRow(id,false);if(c.get("reopened_correction_id")!=null){long correction=number(c.get("reopened_correction_id"));sql.db.update("UPDATE community_correction_requests SET status='DEFERRED',lock_version=lock_version+1 WHERE id=?",correction);}
  sql.db.update("UPDATE community_governance_cases SET status=CASE WHEN risk_assessment='ORDINARY' THEN 'APPEAL_PENDING' ELSE 'WAITING_PROFESSIONAL' END,appeal_rounds=?,reopened_correction_id=NULL,lock_version=lock_version+1 WHERE id=?",round,id);
 }
 public void resolveAppeal(long appeal,long reviewer,String status,String summary,long decision){sql.db.update("UPDATE community_appeals SET status=?,reviewer_id=?,resolution=?,result_decision_id=?,lock_version=lock_version+1 WHERE id=?",status,reviewer,summary,decision,appeal);}
 public long createIntake(long id,long decision,long author,String reason,String evidence,String hash,Instant now,Instant due,String calendar){
  if(sql.count("SELECT COUNT(*) FROM community_appeal_intake_requests WHERE decision_id=? AND (status='PENDING' OR request_sha256=?)",decision,hash)>0)throw ApiException.conflict("已有待处理或相同材料的逾期申请");
  return sql.insert("INSERT INTO community_appeal_intake_requests(case_id,decision_id,applicant_id,reason,evidence,request_sha256,created_at,review_due_at,calendar_snapshot) VALUES(?,?,?,?,?,?,?,?,?)",id,decision,author,reason,evidence,hash,GovernanceClock.utc(now),GovernanceClock.utc(due),calendar);
 }
 public void resolveIntake(long id,long reviewer,String status,String summary,Long appeal){sql.db.update("UPDATE community_appeal_intake_requests SET status=?,reviewer_id=?,resolution=?,appeal_id=?,lock_version=lock_version+1 WHERE id=?",status,reviewer,summary,appeal,id);}
 public long createCorrection(long id,long actor,Long report,String reason,String evidence,String hash,Instant now,Instant due,String calendar){
  if(sql.count("SELECT COUNT(*) FROM community_correction_requests WHERE case_id=? AND applicant_id=? AND request_sha256=?",id,actor,hash)>0)throw ApiException.conflict("相同补充材料已提交");
  return sql.insert("INSERT INTO community_correction_requests(case_id,applicant_id,report_id,reason,evidence,request_sha256,created_at,review_due_at,calendar_snapshot) VALUES(?,?,?,?,?,?,?,?,?)",id,actor,report,reason,evidence,hash,GovernanceClock.utc(now),GovernanceClock.utc(due),calendar);
 }
 public void reviewCorrection(long id,long actor,String status,String summary){sql.db.update("UPDATE community_correction_requests SET status=?,reviewer_id=?,resolution=?,lock_version=lock_version+1 WHERE id=?",status,actor,summary,id);}
 public void reopen(long id,long correction){sql.db.update("UPDATE community_governance_cases SET status='OPEN',reopened_correction_id=?,lock_version=lock_version+1 WHERE id=?",correction,id);}
 public void finishCorrection(long id,long decision){sql.db.update("UPDATE community_correction_requests SET status='RESOLVED',result_decision_id=?,lock_version=lock_version+1 WHERE id=?",decision,id);sql.db.update("UPDATE community_governance_cases SET reopened_correction_id=NULL WHERE reopened_correction_id=?",id);}
 public void bump(long id){sql.db.update("UPDATE community_governance_cases SET lock_version=lock_version+1 WHERE id=?",id);}
 public void refer(long id,String risk,String reason){sql.db.update("UPDATE community_governance_cases SET status='WAITING_PROFESSIONAL',risk_assessment=?,risk_reason=?,lock_version=lock_version+1 WHERE id=?",risk,reason,id);}
 public long recuse(long id,long actor,String reason,Instant now){if(sql.count("SELECT COUNT(*) FROM community_case_recusals WHERE case_id=? AND user_id=?",id,actor)>0)throw ApiException.conflict("已记录本案回避");return sql.insert("INSERT INTO community_case_recusals(case_id,user_id,reason,created_at) VALUES(?,?,?,?)",id,actor,reason,GovernanceClock.utc(now));}
 public Map<String,Object> receipt(long actor,String kind,long result){
  if(kind.equals("GOV_DECISION")){var d=decision(result);var c=caseRow(number(d.get("case_id")),false);return map("id",sid(d.get("id")),"caseId",sid(d.get("case_id")),"action",d.get("action"),"scope",d.get("scope"),"publicSummary",d.get("public_summary"),"appealDeadline",utc(d.get("appeal_deadline")),"currentDecisionId",sid(c.get("current_decision_id")),"caseLockVersion",c.get("lock_version"),"staleResult",!Objects.equals(d.get("id"),c.get("current_decision_id")));}
  String table=switch(kind){case "GOV_APPEAL"->"community_appeals";case "GOV_INTAKE"->"community_appeal_intake_requests";case "GOV_CORRECTION"->"community_correction_requests";default->null;};
  if(table!=null){var r=request(table,result,false);return requestView(r,true);}
  var c=caseRow(result,false);return map("id",sid(c.get("id")),"caseId",sid(c.get("id")),"status",c.get("status"),"lockVersion",c.get("lock_version"));
 }
 public static Map<String,Object> decisionView(Map<String,Object> d,boolean internal){
  var r=map("id",sid(d.get("id")),"caseId",sid(d.get("case_id")),"sequenceNo",d.get("sequence_no"),"previousDecisionId",sid(d.get("previous_decision_id")),"kind",d.get("decision_kind"),"action",d.get("action"),"scope",d.get("scope"),"reasonCode",d.get("reason_code"),"publicSummary",d.get("public_summary"),"appealDeadline",utc(d.get("appeal_deadline")),"createdAt",utc(d.get("created_at")));
  if(internal)r.putAll(map("actorId",sid(d.get("actor_id")),"reasonText",d.get("reason_text"),"policyBasis",d.get("policy_basis"),"riskReason",d.get("risk_reason")));return r;
 }
 public static Map<String,Object> requestView(Map<String,Object> r,boolean internal){
  var view=map("id",sid(r.get("id")),"caseId",sid(r.get("case_id")),"decisionId",sid(r.get("decision_id")),"roundNo",r.get("round_no"),"status",r.get("status"),"reason",r.get("reason"),"evidence",r.get("evidence"),"resolution",r.get("resolution"),"resultDecisionId",sid(r.get("result_decision_id")),"appealId",sid(r.get("appeal_id")),"lockVersion",r.get("lock_version"),"createdAt",utc(r.get("created_at")),"reviewDueAt",utc(r.get("review_due_at")));
  if(internal)view.putAll(map("applicantId",sid(r.get("applicant_id")),"reviewerId",sid(r.get("reviewer_id")),"calendarSnapshot",r.get("calendar_snapshot")));return view;
 }
 public PageResult<Map<String,Object>> history(String table,long id,Long applicant,int page,int size,boolean internal){
  if(!REQUESTS.contains(table)&&!Set.of("community_governance_decisions","community_governance_events","community_case_recusals").contains(table))throw new IllegalArgumentException("Unknown history table");
  int offset=PageResult.offset(page,size);String where=" WHERE case_id=?"+(applicant==null?"":" AND applicant_id=?");var args=new ArrayList<Object>();args.add(id);if(applicant!=null)args.add(applicant);
  long count=sql.count("SELECT COUNT(*) FROM "+table+where,args.toArray());args.add(size);args.add(offset);
  var rows=sql.db.queryForList("SELECT "+requestColumns(table)+" FROM "+table+" r"+where+" ORDER BY id DESC LIMIT ? OFFSET ?",args.toArray());
  var mapped=rows.stream().map(r->table.equals("community_governance_decisions")?decisionView(r,internal):REQUESTS.contains(table)?requestView(r,internal):map("id",sid(r.get("id")),"actorId",sid(r.get(table.equals("community_case_recusals")?"user_id":"actor_id")),"type",r.get("event_type"),"reason",r.get("reason"),"payload",r.get("payload"),"createdAt",utc(r.get("created_at")))).toList();
  return new PageResult<>(page,size,count,mapped);
 }
 public List<Map<String,Object>> pending(String table,Instant now){if(!REQUESTS.contains(table))throw new IllegalArgumentException("Unknown reminder table");return sql.db.queryForList("SELECT * FROM "+table+" WHERE status IN ('PENDING','DEFERRED') AND review_due_at<=? AND reminded_at IS NULL ORDER BY id LIMIT 50",GovernanceClock.utc(now));}
 public void reminded(String table,long id,Instant now){if(!REQUESTS.contains(table))throw new IllegalArgumentException("Unknown reminder table");sql.db.update("UPDATE "+table+" SET reminded_at=? WHERE id=? AND reminded_at IS NULL",GovernanceClock.utc(now),id);}
 public List<Long> handlers(long id,long author,String permission){return sql.db.queryForList("SELECT DISTINCT u.id FROM sys_users u JOIN sys_user_roles ur ON ur.user_id=u.id JOIN sys_role_permissions rp ON rp.role_id=ur.role_id JOIN sys_permissions p ON p.id=rp.permission_id WHERE u.status='ACTIVE' AND p.code=? ORDER BY u.id",Long.class,permission).stream().filter(a->!conflicted(a,id,author,true)).toList();}
}
