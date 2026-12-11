package cn.tcm.platform.community.infrastructure;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.application.CommunitySourceHash;
import cn.tcm.platform.community.domain.CommunityCirclePolicy;
import com.fasterxml.jackson.databind.*;
import org.springframework.stereotype.Repository;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.application.GovernanceClock.*;

@Repository
public class CommunityCircleRepository {
 public static final String GOVERN="community:section:govern";
 public static final String RESOURCE_WRITABLE="NOT EXISTS(SELECT 1 FROM community_post_profiles ccp JOIN community_circles cc ON cc.id=ccp.circle_id WHERE ccp.resource_id=r.id AND cc.lifecycle='ARCHIVED')";
 private final ContentSupport sql;private final ObjectMapper json;
 public CommunityCircleRepository(ContentSupport sql,ObjectMapper json){this.sql=sql;this.json=json;}
 public static Long nullableNumber(Object value){return value==null?null:number(value);}
 public void active(long actor){if(sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)throw ApiException.unauthorized();}
 public Map<String,Object> row(long id,boolean lock){return sql.row("SELECT * FROM community_circles WHERE id=?"+(lock?" FOR UPDATE":""),id);}
 public void writable(long id){var c=row(id,true);if(c.get("lifecycle").equals("ARCHIVED"))throw ApiException.conflict("专题圈已归档，当前为只读状态");}
 public Long resourceCircle(long resource){var rows=sql.db.queryForList("SELECT circle_id FROM community_post_profiles WHERE resource_id=?",Long.class,resource);return rows.isEmpty()?null:rows.get(0);}
 /** Account locks must precede this call; circle binding is immutable after post creation. */
 public void lockResource(long resource,boolean requireWritable){Long id=resourceCircle(resource);if(id!=null){row(id,true);if(requireWritable)writable(id);}}
 public JsonNode tree(Object value){try{return json.readTree(value.toString());}catch(Exception e){throw ApiException.conflict("圈子历史数据损坏，请联系管理员");}}
 public CommunityCirclePolicy policy(long id){return CommunityCirclePolicy.parse(id,tree(sql.row("SELECT config FROM community_circle_policies WHERE id=?",id).get("config")));}
 public CommunityCirclePolicy current(){var h=sql.row("SELECT policy_id FROM community_circle_policy_head WHERE id=1 FOR SHARE");return policy(number(h.get("policy_id")));}
 public void event(Long circle,Long application,Long actor,String kind,String key,Object payload){sql.db.update("INSERT INTO community_circle_events(circle_id,application_id,actor_id,event_type,event_key,payload) VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id",circle,application,actor,kind,key,CommunitySourceHash.json(payload));}
 public boolean participant(long actor){return sql.has(actor,"community:post");}
 public Map<String,Object> detail(long actor,long id){active(actor);var c=row(id,false);var metric=sql.db.queryForList("SELECT snapshot,outcome FROM community_circle_evaluations WHERE circle_id=? ORDER BY id DESC LIMIT 1",id);
  Map<String,Object> summary=null;if(!metric.isEmpty()){var s=tree(metric.get(0).get("snapshot"));summary=map("members",s.path("members").size(),"establishedMembers",s.path("establishedMembers").asInt(),"authors",s.path("authors").size(),"posts",s.path("posts").size(),"outcome",metric.get(0).get("outcome"),"unmet",s.path("unmet"));}
  boolean own=Objects.equals(nullableNumber(c.get("owner_id")),actor),writable=!c.get("lifecycle").equals("ARCHIVED");
  return map("id",sid(id),"name",c.get("name"),"description",c.get("description"),"rulesText",c.get("rules_text"),"theme",c.get("theme"),"creatorId",sid(c.get("creator_id")),"ownerId",sid(c.get("owner_id")),"lifecycle",c.get("lifecycle"),"managementStatus",c.get("management_status"),"deadline",utc(c.get("deadline")),"extensionCount",c.get("extension_count"),"lockVersion",c.get("lock_version"),"memberCount",sql.count("SELECT COUNT(*) FROM community_circle_members m JOIN sys_users u ON u.id=m.user_id WHERE circle_id=? AND state='JOINED' AND u.status='ACTIVE'",id),"joined",sql.count("SELECT COUNT(*) FROM community_circle_members WHERE circle_id=? AND user_id=? AND state='JOINED'",id,actor)==1,"writable",writable,"canManage",own&&writable,"canPost",participant(actor)&&writable,"metrics",summary);
 }
 public PageResult<Map<String,Object>> list(long actor,String q,boolean mine,int page,int size){active(actor);int offset=PageResult.offset(page,size);if(q==null)q="";if(q.length()>100)throw ApiException.invalid("搜索词最多100字");String where=" WHERE c.name LIKE ? ESCAPE '!'";var args=new ArrayList<Object>();args.add("%"+q.replace("!","!!").replace("%","!%").replace("_","!_")+"%");if(mine){where+=" AND (c.owner_id=? OR EXISTS(SELECT 1 FROM community_circle_members m WHERE m.circle_id=c.id AND m.user_id=? AND m.state='JOINED'))";args.add(actor);args.add(actor);}long count=sql.count("SELECT COUNT(*) FROM community_circles c"+where,args.toArray());args.add(size);args.add(offset);return new PageResult<>(page,size,count,sql.db.queryForList("SELECT c.id FROM community_circles c"+where+" ORDER BY c.id DESC LIMIT ? OFFSET ?",Long.class,args.toArray()).stream().map(id->detail(actor,id)).toList());}
 public Map<String,Object> application(long actor,long id,boolean governance){active(actor);var a=sql.row("SELECT * FROM community_circle_applications WHERE id=?",id);if(governance)sql.require(actor,GOVERN);else if(number(a.get("applicant_id"))!=actor)throw ApiException.missing();return applicationView(a);}
 public Map<String,Object> applicationView(Map<String,Object> a){return map("id",sid(a.get("id")),"applicantId",sid(a.get("applicant_id")),"circleId",sid(a.get("circle_id")),"kind",a.get("kind"),"payload",tree(a.get("payload")),"eligibility",tree(a.get("eligibility_snapshot")),"risk",tree(a.get("risk_snapshot")),"reviewClass",a.get("review_class"),"status",a.get("status"),"lockVersion",a.get("lock_version"),"reason",a.get("reason"),"createdAt",utc(a.get("created_at")));}
 public PageResult<Map<String,Object>> evaluations(long actor,long circle,int page,int size){
  active(actor);sql.require(actor,GOVERN);row(circle,false);int offset=PageResult.offset(page,size);
  long total=sql.count("SELECT COUNT(*) FROM community_circle_evaluations WHERE circle_id=?",circle);
  var items=sql.db.queryForList("SELECT * FROM community_circle_evaluations WHERE circle_id=? ORDER BY id DESC LIMIT ? OFFSET ?",circle,size,offset).stream().map(e->map("id",sid(e.get("id")),"circleId",sid(e.get("circle_id")),"policyId",sid(e.get("policy_id")),"cutoffAt",utc(e.get("cutoff_at")),"expectedDeadline",utc(e.get("expected_deadline")),"outcome",e.get("outcome"),"snapshot",tree(e.get("snapshot")))).toList();
  return new PageResult<>(page,size,total,items);
 }
 public PageResult<Map<String,Object>> applications(long actor,boolean governance,int page,int size){active(actor);if(governance)sql.require(actor,GOVERN);int offset=PageResult.offset(page,size);String where=governance?" WHERE status IN ('PENDING','WAITING_PROFESSIONAL')":" WHERE applicant_id=?";var args=new ArrayList<Object>();if(!governance)args.add(actor);long total=sql.count("SELECT COUNT(*) FROM community_circle_applications"+where,args.toArray());args.add(size);args.add(offset);return new PageResult<>(page,size,total,sql.db.queryForList("SELECT * FROM community_circle_applications"+where+" ORDER BY id DESC LIMIT ? OFFSET ?",args.toArray()).stream().map(this::applicationView).toList());}
}
