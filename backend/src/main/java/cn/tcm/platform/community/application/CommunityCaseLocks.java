package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.infrastructure.*;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.function.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Component
public class CommunityCaseLocks {
 public record Target(long id,long resource,long section,long resourceOwner,long author,Long comment,long revision,Set<Long> participants) {}
 private final CommunityCircleRepository circles;private final ContentSupport sql;private final CommunityWorkflowRepository workflow;private final CommunityWriteGuard writes;
 private final CommunityPostRepository posts;private final CommunityCommentRepository comments;private final CommunitySectionRepository sections;
 public CommunityCaseLocks(CommunityCircleRepository circles,ContentSupport sql,CommunityWorkflowRepository workflow,CommunityWriteGuard writes,CommunityPostRepository posts,CommunityCommentRepository comments,CommunitySectionRepository sections){this.circles=circles;this.sql=sql;this.workflow=workflow;this.writes=writes;this.posts=posts;this.comments=comments;this.sections=sections;}
 public Target locate(long id){
  var c=workflow.caseRow(id,false);Long comment=c.get("comment_id")==null?null:number(c.get("comment_id"));var location=comment==null?null:comments.locate(comment);
  long resource=comment==null?number(c.get("resource_id")):location.resourceId();var p=posts.locate(resource);
  long author=comment==null?p.ownerId():location.authorId(),revision=number(c.get(comment==null?"resource_revision_id":"comment_revision_id"));
  var participants=new TreeSet<>(workflow.participants(id));participants.add(author);participants.add(p.ownerId());
  return new Target(id,resource,p.sectionId(),p.ownerId(),author,comment,revision,Set.copyOf(participants));
 }
 public Map<String,Object> lock(Target t){
  circles.lockResource(t.resource(),false);sections.lockHierarchy(t.section());var p=posts.lock(new CommunityPostRepository.Target(t.resource(),t.resourceOwner(),t.section()));
  if(t.comment()!=null){var comment=comments.locate(t.comment());if(comment.resourceId()!=t.resource()||comment.authorId()!=t.author())throw ApiException.conflict("案件目标归属已变化");comments.lock(comment);}
  var c=workflow.caseRow(t.id(),true);var current=workflow.participants(t.id());if(!t.participants().containsAll(current))throw ApiException.conflict("案件参与者已变化，请重新核对");
  if(!Objects.equals(c.get(t.comment()==null?"resource_revision_id":"comment_revision_id"),t.revision()))throw ApiException.conflict("案件版本已变化");return c;
 }
 public <T> T command(long actor,long id,String operation,String key,Object payload,String permission,BiFunction<Target,Map<String,Object>,CommunityWriteGuard.Result> action,Function<CommunityWriteGuard.Result,T> view){
  Target t=locate(id);return writes.executeLocked(actor,t.participants(),operation,key,CommunitySourceHash.canonical(payload),null,()->{workflow.active(actor);if(permission!=null)workflow.require(actor,permission);},gate->action.apply(t,lock(t)),view);
 }
 public static void version(Map<String,Object> c,Integer expected){if(expected==null||expected<0||((Number)c.get("lock_version")).intValue()!=expected)throw ApiException.conflict("案件状态已变化，请重新核对");}
 public static void requestVersion(Map<String,Object> r,Integer expected){if(expected==null||expected<0||((Number)r.get("lock_version")).intValue()!=expected)throw ApiException.conflict("申请状态已变化，请重新核对");}
 public void eligible(long actor,Target t,boolean independent,Boolean declared){if(!Boolean.TRUE.equals(declared))throw ApiException.invalid("须确认不存在本案利益冲突");if(workflow.conflicted(actor,t.id(),t.author(),independent))throw new ApiException(403,"CASE_RECUSAL_REQUIRED","参与本案或存在利益冲突，须回避处理");}
 public static void ordinary(Map<String,Object> c){if(!"ORDINARY".equals(c.get("risk_assessment"))||"WAITING_PROFESSIONAL".equals(c.get("status")))throw ApiException.conflict("本案尚需专业或独立复核，不能普通放行");}
}
