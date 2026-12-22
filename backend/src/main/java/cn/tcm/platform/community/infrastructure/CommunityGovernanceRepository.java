package cn.tcm.platform.community.infrastructure;

import static cn.tcm.platform.operations.infrastructure.NotificationRepository.receipt;
import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Repository;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

/** Fixed accepted versions only; never joins an author's latest/candidate revision. */
@Repository
public class CommunityGovernanceRepository {
 private final ContentSupport sql;
 public CommunityGovernanceRepository(ContentSupport sql) { this.sql=sql; }
 private static String targetColumn(boolean comment) { return comment ? "comment_id" : "resource_id"; }
 private static String versionColumn(boolean comment) { return comment ? "comment_revision_id" : "resource_revision_id"; }
 public long caseFor(boolean comment,long target,long revision) {
  String targetCol=targetColumn(comment),versionCol=versionColumn(comment);
  sql.db.update("INSERT INTO community_governance_cases("+targetCol+","+versionCol+") VALUES(?,?) ON DUPLICATE KEY UPDATE id=id",target,revision);
  return number(sql.row("SELECT id FROM community_governance_cases WHERE "+targetCol+"=? AND "+versionCol+"=? FOR UPDATE",target,revision).get("id"));
 }
 public long receive(long actor,boolean comment,long target,long revision,long caseId,String reason,String description) {
  long report=sql.insert("INSERT INTO community_reports(reporter_id,"+targetColumn(comment)+","+versionColumn(comment)+",case_id,snapshot_status,reason_code,description) VALUES(?,?,?,?,'BOUND',?,?)",actor,target,revision,caseId,reason,description);
  sql.db.update("INSERT INTO community_report_events(case_id,report_id,actor_id,event_type) VALUES(?,?,?,'REPORT_RECEIVED')",caseId,report,actor);
  sql.audit(actor,"COMMUNITY_REPORT_RECEIVED","COMMUNITY_REPORT",report);
  receipt(sql.db,actor,"REPORT_SUBMITTED",report,"举报已提交","可查看本人举报记录和处理进度。","/account/reports/"+report);
  return report;
 }
 private static Map<String,Object> reportView(Map<String,Object> r,boolean governance) {
  boolean comment=r.get("comment_id")!=null;
  var view=map("id",sid(r.get("id")),"caseId",sid(r.get("case_id")),"targetKind",comment?"COMMENT":"RESOURCE",
   "targetId",sid(r.get(comment?"comment_id":"resource_id")),"observedRevisionId",sid(r.get(comment?"comment_revision_id":"resource_revision_id")),
   "reasonCode",r.get("reason_code"),"description",r.get("description"),"status",r.get("status"),"snapshotStatus",r.get("snapshot_status"),"createdAt",utc(r.get("created_at")));
  if(governance)view.put("reporterId",sid(r.get("reporter_id")));
  return view;
 }
 public Map<String,Object> own(long actor,long id) {return reportView(sql.row("SELECT * FROM community_reports WHERE id=? AND reporter_id=?",id,actor),false);}
 public PageResult<Map<String,Object>> ownList(long actor,String status,int page,int size) {
  int offset=PageResult.offset(page,size);String where=" WHERE reporter_id=?"+(status==null?"":" AND status=?");
  var args=new ArrayList<Object>();args.add(actor);if(status!=null)args.add(status);
  long count=sql.count("SELECT COUNT(*) FROM community_reports"+where,args.toArray());args.add(size);args.add(offset);
  var items=sql.db.queryForList("SELECT * FROM community_reports"+where+" ORDER BY id DESC LIMIT ? OFFSET ?",args.toArray()).stream().map(r->reportView(r,false)).toList();
  return new PageResult<>(page,size,count,items);
 }
 private static Map<String,Object> caseView(Map<String,Object> r) {
  boolean comment=r.get("comment_id")!=null;
  return map("id",sid(r.get("id")),"targetKind",comment?"COMMENT":"RESOURCE","targetId",sid(r.get(comment?"comment_id":"resource_id")),
   "observedRevisionId",sid(r.get(comment?"comment_revision_id":"resource_revision_id")),"status",r.get("status"),"lockVersion",r.get("lock_version"),
   "createdAt",utc(r.get("created_at")),"reportCount",r.get("report_count"),"canDecide",false);
 }
 private static final String CASE_SELECT="SELECT c.*,(SELECT COUNT(*) FROM community_reports r WHERE r.case_id=c.id) report_count FROM community_governance_cases c";
 public PageResult<Map<String,Object>> cases(String status,int page,int size) {
  return cases(status,page,size,null);
 }
 public PageResult<Map<String,Object>> cases(String status,int page,int size,Long appealActor) {
  int offset=PageResult.offset(page,size);String where=status==null?"":" WHERE c.status=?";
  var filters=new ArrayList<Object>();if(status!=null)filters.add(status);
  if(appealActor!=null){where+=(where.isEmpty()?" WHERE ":" AND ")+"(EXISTS(SELECT 1 FROM community_appeals a WHERE a.case_id=c.id AND a.status='PENDING') OR EXISTS(SELECT 1 FROM community_appeal_intake_requests a WHERE a.case_id=c.id AND a.status='PENDING')) AND NOT EXISTS(SELECT 1 FROM community_reports r WHERE r.case_id=c.id AND r.reporter_id=?) AND NOT EXISTS(SELECT 1 FROM community_governance_decisions d WHERE d.case_id=c.id AND (d.actor_id=? OR d.author_id=?)) AND NOT EXISTS(SELECT 1 FROM community_case_recusals x WHERE x.case_id=c.id AND x.user_id=?)";Collections.addAll(filters,appealActor,appealActor,appealActor,appealActor);}
  Object[] filter=filters.toArray();
  long count=sql.count("SELECT COUNT(*) FROM community_governance_cases c"+where,filter);
  var args=new ArrayList<>(Arrays.asList(filter));args.add(size);args.add(offset);
  return new PageResult<>(page,size,count,sql.db.queryForList(CASE_SELECT+where+" ORDER BY c.id DESC LIMIT ? OFFSET ?",args.toArray()).stream().map(CommunityGovernanceRepository::caseView).toList());
 }
 public Map<String,Object> fixedTarget(Map<String,Object> row) {
  boolean comment=row.get("comment_id")!=null;
  var target=comment
   ?sql.row("SELECT v.body,'PLAIN_TEXT' source_format FROM community_comment_revisions v WHERE v.comment_id=? AND v.id=?",row.get("comment_id"),row.get("comment_revision_id"))
   :sql.row("SELECT v.title,v.body,COALESCE(p.source_format,'PLAIN_TEXT') source_format FROM content_revisions v LEFT JOIN community_revision_profiles p ON p.resource_id=v.resource_id AND p.revision_id=v.id WHERE v.resource_id=? AND v.id=?",row.get("resource_id"),row.get("resource_revision_id"));
  return map("title",target.get("title"),"body",target.get("body"),"sourceFormat",target.get("source_format"));
 }
 public Map<String,Object> detail(long id,int reportPage,int eventPage,int size) {
  int reportOffset=PageResult.offset(reportPage,size),eventOffset=PageResult.offset(eventPage,size);
  var row=sql.row(CASE_SELECT+" WHERE c.id=?",id);var result=caseView(row);result.put("target",fixedTarget(row));
  var reports=sql.db.queryForList("SELECT * FROM community_reports WHERE case_id=? ORDER BY id LIMIT ? OFFSET ?",id,size,reportOffset).stream().map(r->reportView(r,true)).toList();
  result.put("reports",new PageResult<>(reportPage,size,number(row.get("report_count")),reports));
  var events=sql.db.queryForList("SELECT * FROM community_report_events WHERE case_id=? ORDER BY id LIMIT ? OFFSET ?",id,size,eventOffset).stream().map(e->map("id",sid(e.get("id")),"reportId",sid(e.get("report_id")),"actorId",sid(e.get("actor_id")),"eventType",e.get("event_type"),"createdAt",utc(e.get("created_at")))).toList();
  result.put("events",new PageResult<>(eventPage,size,sql.count("SELECT COUNT(*) FROM community_report_events WHERE case_id=?",id),events));
  return result;
 }
}
