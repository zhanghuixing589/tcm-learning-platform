package cn.tcm.platform.community.application;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.infrastructure.CommunityCircleRepository;
import cn.tcm.platform.operations.infrastructure.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.application.GovernanceClock.*;
import static cn.tcm.platform.content.application.PublishedResourceAccess.*;

@Service
public class CommunityCircleEvaluation {
 private final ContentSupport sql;private final CommunityCircleRepository circles;private final CommunityWriteGuard writes;private final NotificationRepository notices;private final Clock clock;
 public CommunityCircleEvaluation(ContentSupport sql,CommunityCircleRepository circles,CommunityWriteGuard writes,NotificationRepository notices,Clock clock){this.sql=sql;this.circles=circles;this.writes=writes;this.notices=notices;this.clock=clock;}
 /** One short transaction per circle; circle lock serializes membership/content/case mutations. */
 @Transactional(isolation=Isolation.READ_COMMITTED)
 public String evaluate(long circle){
  var initial=circles.row(circle,false);Long owner=CommunityCircleRepository.nullableNumber(initial.get("owner_id"));if(owner==null)return "PAUSED";
  var people=new TreeSet<>(sql.db.queryForList("SELECT user_id FROM community_circle_members WHERE circle_id=? AND state='JOINED'",Long.class,circle));people.add(owner);writes.lockAccounts(owner,people);
  var c=circles.row(circle,true);if(!Objects.equals(owner,CommunityCircleRepository.nullableNumber(c.get("owner_id"))))return "RETRY";
  var currentPeople=new TreeSet<>(sql.db.queryForList("SELECT user_id FROM community_circle_members WHERE circle_id=? AND state='JOINED'",Long.class,circle));currentPeople.add(owner);if(!people.equals(currentPeople))return "RETRY";
  if(!c.get("lifecycle").equals("OBSERVING")||!c.get("management_status").equals("MANAGED")||c.get("deadline")==null)return "NOT_DUE";
  Instant cutoff=clock.instant(),deadline=instant(c.get("deadline"));if(cutoff.isBefore(deadline))return "NOT_DUE";var policy=circles.policy(number(c.get("policy_id")));
  var members=sql.db.queryForList("SELECT m.user_id,u.created_at FROM community_circle_members m JOIN sys_users u ON u.id=m.user_id WHERE m.circle_id=? AND m.state='JOINED' AND u.status='ACTIVE' ORDER BY m.user_id",circle).stream().filter(m->circles.participant(number(m.get("user_id")))).map(m->map("userId",sid(m.get("user_id")),"registeredAt",utc(m.get("created_at")))).toList();
  long established=members.stream().filter(m->!cutoff.isBefore(Instant.parse(m.get("registeredAt").toString()).plus(Duration.ofDays(policy.minAccountDays())))).count();
  var posts=sql.db.queryForList("SELECT r.id resource_id,p.id revision_id,r.owner_id"+JOINS+" JOIN community_post_profiles cp ON cp.resource_id=r.id JOIN community_circle_members cm ON cm.circle_id=cp.circle_id AND cm.user_id=r.owner_id AND cm.state='JOINED' WHERE cp.circle_id=? AND r.resource_type='POST' AND "+AVAILABLE+" ORDER BY r.id",circle).stream().filter(p->circles.participant(number(p.get("owner_id")))).map(p->map("resourceId",sid(p.get("resource_id")),"revisionId",sid(p.get("revision_id")),"authorId",sid(p.get("owner_id")))).toList();
  var authors=posts.stream().map(p->p.get("authorId").toString()).distinct().sorted().toList();
  // Unresolved intake, including fixed-version comment cases, defers evaluation; appeals to final decisions are separate.
  var pending=sql.db.queryForList("SELECT DISTINCT gc.id FROM community_governance_cases gc LEFT JOIN community_comments cm ON cm.id=gc.comment_id JOIN community_post_profiles cp ON cp.resource_id=COALESCE(gc.resource_id,cm.resource_id) WHERE cp.circle_id=? AND gc.current_decision_id IS NULL ORDER BY gc.id",Long.class,circle);
  var unmet=new ArrayList<String>();
  if(members.size()<policy.minMembers())unmet.add("有效成员不足"+policy.minMembers()+"人");
  if(established<policy.minEstablishedMembers())unmet.add("注册时长达标成员不足"+policy.minEstablishedMembers()+"人");
  if(authors.size()<policy.minAuthors())unmet.add("有效作者不足"+policy.minAuthors()+"人");
  if(posts.size()<policy.minPosts())unmet.add("有效公开帖子不足"+policy.minPosts()+"篇");
  var snapshot=map("circleVersion",c.get("lock_version"),"members",members,"establishedMembers",established,"posts",posts,"authors",authors,"pendingCases",pending.stream().map(Object::toString).toList(),"policyId",sid(policy.id()),"unmet",unmet);
  String fingerprint=CommunitySourceHash.canonical(snapshot);if(sql.count("SELECT COUNT(*) FROM community_circle_evaluations WHERE circle_id=? AND expected_deadline=? AND fingerprint=?",circle,utc(deadline),fingerprint)>0)return "UNCHANGED";
  boolean meets=unmet.isEmpty();
  String outcome=!pending.isEmpty()?"REPORT_DEFERRED":meets?"FORMAL":number(c.get("extension_count"))==0?"EXTENDED":"ARCHIVED";
  long evaluation=sql.insert("INSERT INTO community_circle_evaluations(circle_id,policy_id,cutoff_at,expected_deadline,snapshot,outcome,fingerprint) VALUES(?,?,?,?,?,?,?)",circle,policy.id(),utc(cutoff),utc(deadline),CommunitySourceHash.json(snapshot),outcome,fingerprint);
  if(outcome.equals("EXTENDED"))sql.db.update("UPDATE community_circles SET extension_count=1,deadline=?,lock_version=lock_version+1 WHERE id=?",utc(cutoff.plus(Duration.ofDays(policy.extensionDays()))),circle);
  else if(!outcome.equals("REPORT_DEFERRED"))sql.db.update("UPDATE community_circles SET lifecycle=?,deadline=NULL,lock_version=lock_version+1 WHERE id=?",outcome,circle);
  String eventKey="circle-observation:"+circle+":"+deadline.toEpochMilli()+":"+outcome;
  circles.event(circle,null,null,"OBSERVATION_"+outcome,eventKey,map("evaluationId",sid(evaluation),"outcome",outcome));
  String title=switch(outcome){
   case "FORMAL" -> "专题圈已转正";
   case "EXTENDED" -> "专题圈观察期已延长";
   case "ARCHIVED" -> "专题圈已归档";
   default -> "专题圈评估暂缓";
  };
  String path="/community/circles/"+circle;
  notices.send(owner,eventKey,"CIRCLE_OBSERVATION",title,"请在圈子详情查看评估进度和达标指标。",path,null,cutoff);
  if(!"REPORT_DEFERRED".equals(outcome))for(var member:members){
   long recipient=Long.parseLong(member.get("userId").toString());
   if(recipient!=owner)notices.send(recipient,eventKey,"CIRCLE_OBSERVATION",title,
           "请在圈子详情查看当前状态。",path,null,cutoff);
  }
  return outcome;
 }
}
