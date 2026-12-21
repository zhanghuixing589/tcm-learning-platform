package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.infrastructure.*;
import org.springframework.stereotype.Component;
import java.util.*;
import java.util.function.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Component
public class CommunityRiskLocks {
 public record Target(long evaluation,long resource,long owner,long author,long section,Long comment,long revision,Set<Long> participants,List<CommunityCommentRepository.Location> comments){}
 public record Locked(Target target,Map<String,Object> evaluation,CommunityPostRepository.LockedPost post,CommunitySectionRepository.Hierarchy hierarchy,CommunityCommentRepository.LockedComment comment){}
 private final CommunityCircleRepository circles;private final ContentSupport sql;private final CommunityRiskRepository risks;private final CommunityPostRepository posts;private final CommunityCommentRepository comments;private final CommunitySectionRepository sections;private final CommunityWriteGuard writes;
 public CommunityRiskLocks(CommunityCircleRepository circles,ContentSupport sql,CommunityRiskRepository risks,CommunityPostRepository posts,CommunityCommentRepository comments,CommunitySectionRepository sections,CommunityWriteGuard writes){this.circles=circles;this.sql=sql;this.risks=risks;this.posts=posts;this.comments=comments;this.sections=sections;this.writes=writes;}
 public Target locate(long id){var e=risks.get(id,false);Long comment=e.get("comment_id")==null?null:number(e.get("comment_id"));var chain=new TreeMap<Long,CommunityCommentRepository.Location>();long resource;
  if(comment!=null){var c=comments.locate(comment);resource=c.resourceId();chain.put(c.id(),c);if(c.rootId()!=null)chain.put(c.rootId(),comments.locate(c.rootId()));if(c.parentId()!=null)chain.put(c.parentId(),comments.locate(c.parentId()));}else resource=number(e.get("resource_id"));
  var p=posts.locate(resource);long author=comment==null?p.ownerId():chain.get(comment).authorId();var people=new TreeSet<Long>();people.add(author);people.add(p.ownerId());for(var c:chain.values())people.add(c.authorId());
  return new Target(id,resource,p.ownerId(),author,p.sectionId(),comment,number(e.get(comment==null?"resource_revision_id":"comment_revision_id")),Set.copyOf(people),List.copyOf(chain.values()));
 }
 public Locked lock(Target t){circles.lockResource(t.resource(),false);var hierarchy=sections.lockHierarchy(t.section());var post=posts.lock(new CommunityPostRepository.Target(t.resource(),t.owner(),t.section()));CommunityCommentRepository.LockedComment targetComment=null;for(var location:t.comments()){var locked=comments.lock(location);if(Objects.equals(t.comment(),location.id()))targetComment=locked;}
  var e=risks.get(t.evaluation(),true);if(number(e.get("submitted_by"))!=t.author()||number(e.get(t.comment()==null?"resource_revision_id":"comment_revision_id"))!=t.revision())throw ApiException.conflict("风险目标或作者已变化");return new Locked(t,e,post,hierarchy,targetComment);
 }
 public <T>T command(long actor,long evaluation,String operation,String key,Object input,boolean staff,Function<Locked,CommunityWriteGuard.Result> action,Function<CommunityWriteGuard.Result,T> receipt){var target=locate(evaluation);return writes.executeLocked(actor,target.participants(),operation+":"+evaluation,key,CommunitySourceHash.canonical(input),null,()->{active(actor);if(staff)sql.require(actor,"community:case:manage");else if(actor!=target.author())throw ApiException.missing();},gate->action.apply(lock(target)),receipt);}
 public void active(long actor){if(sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",actor)!=1)throw ApiException.unauthorized();}
 public int targetVersion(Locked locked){return locked.comment()==null?locked.post().lockVersion():locked.comment().lockVersion();}
 public static void version(Object value,Integer expected,String label){if(expected==null||expected<0||number(value)!=expected)throw ApiException.conflict(label+"已变化，请重新核对");}
 public void eligible(long actor,Locked locked,Boolean declaration){if(!Boolean.TRUE.equals(declaration))throw ApiException.invalid("须确认不存在本任务利益冲突");var t=locked.target();if(actor==t.author()||sql.count("SELECT COUNT(*) FROM community_risk_events ev JOIN community_risk_evaluations e ON e.id=ev.evaluation_id WHERE ev.actor_id=? AND ev.event_type='ACTOR_RECUSED' AND ((e.resource_revision_id IS NOT NULL AND e.resource_revision_id=?) OR (e.comment_revision_id IS NOT NULL AND e.comment_revision_id=?))",actor,t.comment()==null?t.revision():null,t.comment()!=null?t.revision():null)>0)throw new ApiException(403,"CASE_RECUSAL_REQUIRED","本任务需要回避处理");}
 public void candidate(Locked locked){var t=locked.target();var row=sql.row(t.comment()==null?"SELECT candidate_revision_id,published_revision_id FROM content_resources WHERE id=?":"SELECT candidate_revision_id,published_revision_id FROM community_comments WHERE id=?",t.comment()==null?t.resource():t.comment());if(number(locked.evaluation().get("active"))!=1||row.get("candidate_revision_id")==null||number(row.get("candidate_revision_id"))!=t.revision())throw ApiException.conflict("候选已撤回、替换或不再有效");Object base=locked.evaluation().get(t.comment()==null?"base_resource_revision_id":"base_comment_revision_id");if(!Objects.equals(base,row.get("published_revision_id")))throw ApiException.conflict("候选基准公开版已变化");}
 public void publishable(Locked locked){var t=locked.target();circles.lockResource(t.resource(),true);locked.hierarchy().requireWritable();if(sql.count("SELECT COUNT(*) FROM sys_users WHERE id=? AND status='ACTIVE'",t.author())!=1||!sql.has(t.author(),"community:post"))throw ApiException.conflict("作者已失去当前发表资格");
  if (!interactionAllowed(t)) throw ApiException.conflict("评论当前不可公开");
  if(t.comment()==null){if(!locked.post().type().equals("POST"))throw ApiException.conflict("旧文章审核仍暂停，风险核查不能直接发布");if(!Set.of("DRAFT","PUBLISHED").contains(locked.post().status()))throw ApiException.conflict("原下架或归档不能由风险核查恢复");if(sql.count("SELECT COUNT(*) FROM community_content_restrictions WHERE resource_id=? AND active=1 AND (scope='RESOURCE' OR resource_revision_id=?)",t.resource(),t.revision())>0)throw ApiException.conflict("目标存在独立治理限制");}
  else{if(!posts.isPublic(locked.post())||!locked.post().commentsEnabled()||!"VISIBLE".equals(locked.comment().status()))throw ApiException.conflict("父帖或评论当前不可公开");for(var c:t.comments())if(c.id()!=t.comment()&&!comments.isPublic(comments.lock(c)))throw ApiException.conflict("回复对象已失效");if(sql.count("SELECT COUNT(*) FROM community_content_restrictions WHERE comment_id=? AND active=1 AND (scope='RESOURCE' OR comment_revision_id=?)",t.comment(),t.revision())>0)throw ApiException.conflict("评论存在独立治理限制");}
 }

 boolean interactionAllowed(Target target) {
  if (target.comment()==null) return true;
  var current=target.comments().stream().filter(c->c.id()==target.comment()).findFirst().orElseThrow();
  long recipient=current.parentId()==null ? target.owner()
          : target.comments().stream().filter(c->c.id()==current.parentId()).findFirst().orElseThrow().authorId();
  return !cn.tcm.platform.messaging.infrastructure.BlockRelations.blocked(sql.db,target.author(),recipient);
 }
}
