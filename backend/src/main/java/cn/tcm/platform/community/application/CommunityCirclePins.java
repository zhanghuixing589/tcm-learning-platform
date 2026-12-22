package cn.tcm.platform.community.application;

import cn.tcm.platform.common.*;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.infrastructure.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.content.application.PublishedResourceAccess.*;
import static cn.tcm.platform.community.infrastructure.CommunityCircleRepository.nullableNumber;

/** Circle-scoped pinning reuses section locks without a section-to-circle service cycle. */
@Service
public class CommunityCirclePins {
 private final ContentSupport sql;private final CommunityCircleRepository circles;private final CommunityWriteGuard writes;private final CommunitySectionRepository sections;
 public CommunityCirclePins(ContentSupport sql,CommunityCircleRepository circles,CommunityWriteGuard writes,CommunitySectionRepository sections){this.sql=sql;this.circles=circles;this.writes=writes;this.sections=sections;}
 @Transactional public Map<String,Object> pin(long actor,long circle,long resource,int expected,boolean pinned){
  var target=sql.row("SELECT r.owner_id,cp.circle_id FROM content_resources r JOIN community_post_profiles cp ON cp.resource_id=r.id WHERE r.id=? AND r.resource_type='POST'",resource);writes.lockAccounts(actor,List.of(number(target.get("owner_id"))));var c=circles.row(circle,true);if(!Objects.equals(nullableNumber(target.get("circle_id")),circle))throw ApiException.missing();if(!Objects.equals(nullableNumber(c.get("owner_id")),actor))throw new ApiException(403,"FORBIDDEN","仅当前圈主可管理本圈置顶");circles.writable(circle);
  sql.require(actor,"community:post");long section=number(sql.row("SELECT section_id FROM community_post_profiles WHERE resource_id=?",resource).get("section_id"));sections.lockHierarchy(section).requireWritable();
  sql.row("SELECT id FROM content_resources WHERE id=? FOR UPDATE",resource);
  var cp=sql.row("SELECT *,circle_pinned+0 pin_flag FROM community_post_profiles WHERE resource_id=? FOR UPDATE",resource);if(number(cp.get("circle_pin_version"))!=expected)throw ApiException.conflict("圈内置顶状态已变化");if(sql.count("SELECT COUNT(*)"+JOINS+" WHERE r.id=? AND "+AVAILABLE,resource)!=1)throw ApiException.missing();
  sql.db.update("UPDATE community_post_profiles SET circle_pinned=?,circle_pin_version=circle_pin_version+1 WHERE resource_id=?",pinned,resource);long author=number(target.get("owner_id"));
  if(author!=actor && number(cp.get("pin_flag"))!=(pinned?1:0)){
   sql.db.update("""
     INSERT INTO user_notifications(user_id,event_key,kind,title,body,resource_id,relative_path)
     VALUES(?,?,'CIRCLE_PIN',?,'可查看圈内帖子。',?,?)
     """,author,"circle-pin:"+resource+":"+(expected+1),pinned?"帖子已在圈内置顶":"帖子已取消圈内置顶",resource,"/community/posts/"+resource);
  }
  circles.event(circle,null,actor,"POST_PIN_CHANGED",UUID.randomUUID().toString(),map("resourceId",sid(resource),"pinned",pinned));return map("resourceId",sid(resource),"circleId",sid(circle),"pinned",pinned,"lockVersion",expected+1);
 }
}
