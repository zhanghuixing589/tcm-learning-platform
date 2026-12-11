package cn.tcm.platform.community.application;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.domain.CommunityCirclePolicy;
import cn.tcm.platform.community.infrastructure.CommunityCircleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class CommunityCirclePolicies {
 public record Input(JsonNode config,String reason){}public record Activation(Integer lockVersion,String reason){}
 private final ContentSupport sql;private final CommunityCircleRepository circles;private final CommunityWriteGuard writes;
 public CommunityCirclePolicies(ContentSupport sql,CommunityCircleRepository circles,CommunityWriteGuard writes){this.sql=sql;this.circles=circles;this.writes=writes;}
 private void admin(long actor){circles.active(actor);if(sql.count("SELECT COUNT(*) FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=? AND r.code='ADMIN'",actor)!=1)throw new ApiException(403,"FORBIDDEN","仅管理员可维护圈子政策");}
 public Map<String,Object> view(long id){var p=sql.row("SELECT * FROM community_circle_policies WHERE id=?",id);return map("id",sid(id),"config",circles.tree(p.get("config")),"reason",p.get("reason"),"createdAt",utc(p.get("created_at")));}
 @Transactional(readOnly=true) public Map<String,Object> list(long actor){admin(actor);var h=sql.row("SELECT * FROM community_circle_policy_head WHERE id=1");return map("policyId",sid(h.get("policy_id")),"lockVersion",h.get("lock_version"),"items",sql.db.queryForList("SELECT id FROM community_circle_policies ORDER BY id DESC LIMIT 100",Long.class).stream().map(this::view).toList());}
 public Map<String,Object> create(long actor,String key,Input input){CommunityCirclePolicy.parse(1,input.config());String reason=text(input.reason(),1000,true);return writes.execute(actor,List.of(),"CIRCLE_POLICY_CREATE",key,CommunitySourceHash.canonical(input),null,()->admin(actor),()->{long id=sql.insert("INSERT INTO community_circle_policies(config,reason,created_by) VALUES(?,?,?)",input.config().toString(),reason,actor);sql.audit(actor,"CIRCLE_POLICY_CREATE","CIRCLE_POLICY",id);return new CommunityWriteGuard.Result("CIRCLE_POLICY",id,201);},r->{admin(actor);return view(r.id());});}
 public Map<String,Object> activate(long actor,long id,String key,Activation input){String reason=text(input.reason(),1000,true);return writes.execute(actor,List.of(),"CIRCLE_POLICY_ACTIVATE",key,CommunitySourceHash.canonical(map("id",sid(id),"lockVersion",input.lockVersion(),"reason",reason)),null,()->admin(actor),()->{view(id);var h=sql.row("SELECT * FROM community_circle_policy_head WHERE id=1 FOR UPDATE");CommunityCircleApplications.version(h,input.lockVersion());sql.db.update("UPDATE community_circle_policy_head SET policy_id=?,lock_version=lock_version+1 WHERE id=1",id);sql.audit(actor,"CIRCLE_POLICY_ACTIVATE","CIRCLE_POLICY",id);return new CommunityWriteGuard.Result("CIRCLE_POLICY",id,200);},r->list(actor));}
}
