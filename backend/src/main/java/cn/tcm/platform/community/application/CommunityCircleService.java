package cn.tcm.platform.community.application;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.domain.CommunityCirclePolicy;
import cn.tcm.platform.community.infrastructure.CommunityCircleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.application.GovernanceClock.*;
import static cn.tcm.platform.content.application.PublishedResourceAccess.*;
import static cn.tcm.platform.community.infrastructure.CommunityCircleRepository.nullableNumber;

@Service
public class CommunityCircleService {
 private final ContentSupport sql;private final CommunityCircleRepository circles;private final CommunityWriteGuard writes;private final Clock clock;
 public CommunityCircleService(ContentSupport sql,CommunityCircleRepository circles,CommunityWriteGuard writes,Clock clock){this.sql=sql;this.circles=circles;this.writes=writes;this.clock=clock;}
 public Map<String,Object> eligibility(long actor){circles.active(actor);return eligibility(actor,circles.current());}
 public Map<String,Object> eligibility(long actor,CommunityCirclePolicy p){
  var user=sql.row("SELECT status,created_at FROM sys_users WHERE id=?",actor);var registered=instant(user.get("created_at"));var postIds=sql.db.queryForList("SELECT r.id"+JOINS+" WHERE "+AVAILABLE+" AND r.resource_type='POST' AND r.owner_id=? ORDER BY r.id",Long.class,actor);
  long observing=sql.count("SELECT COUNT(*) FROM community_circles WHERE owner_id=? AND lifecycle='OBSERVING'",actor);var reasons=new ArrayList<String>();
  if(!user.get("status").equals("ACTIVE")||!circles.participant(actor))reasons.add("当前账号没有社区参与资格");if(clock.instant().isBefore(registered.plus(Duration.ofDays(p.minAccountDays()))))reasons.add("注册尚未满"+p.minAccountDays()+"天");if(postIds.size()<p.minPublicPosts())reasons.add("当前有效公开帖子不足"+p.minPublicPosts()+"篇");if(observing>0)reasons.add("已有观察期圈子，延期及举报暂缓仍占用名额");
  return map("eligible",reasons.isEmpty(),"reasons",reasons,"policyId",sid(p.id()),"registeredAt",registered.toString(),"publicPostCount",postIds.size(),"postIds",postIds.stream().map(Object::toString).toList(),"observingCount",observing);
 }
 public void requireEligible(Map<String,Object> e){if(!Boolean.TRUE.equals(e.get("eligible")))throw new ApiException(409,"CIRCLE_INELIGIBLE",String.join("；",(List<String>)e.get("reasons")));}
 @Transactional public Map<String,Object> membership(long actor,long circle,boolean join){
  writes.lockAccounts(actor,List.of());sql.require(actor,"community:post");var c=circles.row(circle,true);boolean owner=Objects.equals(nullableNumber(c.get("owner_id")),actor);if(!join&&owner)throw ApiException.conflict("负责人需先完成正式交接，G5交接流程尚未开放");
  long joined=sql.count("SELECT COUNT(*) FROM community_circle_members WHERE circle_id=? AND user_id=? AND state='JOINED'",circle,actor);
  if(join&&joined==0){circles.writable(circle);sql.db.update("INSERT INTO community_circle_members(circle_id,user_id,state) VALUES(?,?,'JOINED') ON DUPLICATE KEY UPDATE state='JOINED',joined_at=UTC_TIMESTAMP(3),left_at=NULL",circle,actor);circles.event(circle,null,actor,"MEMBER_JOINED",UUID.randomUUID().toString(),Map.of("userId",sid(actor)));}
  if(!join&&joined==1){sql.db.update("UPDATE community_circle_members SET state='LEFT',left_at=UTC_TIMESTAMP(3) WHERE circle_id=? AND user_id=?",circle,actor);circles.event(circle,null,actor,"MEMBER_LEFT",UUID.randomUUID().toString(),Map.of("userId",sid(actor)));}
  return circles.detail(actor,circle);
 }
 /** Called by IdentityService while its sorted actor/target account locks are held. */
 public void disabled(long operator,long user){
  var ids=sql.db.queryForList("SELECT id FROM community_circles WHERE owner_id=? UNION SELECT circle_id FROM community_circle_members WHERE user_id=? AND state='JOINED' ORDER BY 1",Long.class,user,user);
  for(long id:ids){var c=circles.row(id,true);sql.db.update("UPDATE community_circle_members SET state='REMOVED',left_at=? WHERE circle_id=? AND user_id=? AND state='JOINED'",utc(clock.instant()),id,user);
   if(Objects.equals(nullableNumber(c.get("owner_id")),user)){Long remaining=c.get("deadline")==null?null:Math.max(0,Duration.between(clock.instant(),instant(c.get("deadline"))).getSeconds());sql.db.update("UPDATE community_circles SET owner_id=NULL,management_status='UNMANAGED',paused_seconds=?,deadline=NULL,lock_version=lock_version+1 WHERE id=?",remaining,id);}
   circles.event(id,null,operator,"ACCOUNT_DISABLED",UUID.randomUUID().toString(),Map.of("userId",sid(user)));
  }
 }

}
