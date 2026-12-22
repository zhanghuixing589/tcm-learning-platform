package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.infrastructure.*;
import org.springframework.stereotype.Service;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;
import static cn.tcm.platform.community.api.CommunityDtos.*;
import static cn.tcm.platform.community.infrastructure.CommunityPostRepository.*;

/** Inside the caller's account/target transaction; never opens an independent publish transaction. */
@Service
public class CommunityRiskSubmissionService {
 private final ContentSupport sql;private final CommunityRiskRepository risks;private final CommunityPostRepository posts;private final CommunityCommentRepository comments;private final CommunitySectionRepository sections;
 public CommunityRiskSubmissionService(ContentSupport sql,CommunityRiskRepository risks,CommunityPostRepository posts,CommunityCommentRepository comments,CommunitySectionRepository sections){this.sql=sql;this.risks=risks;this.posts=posts;this.comments=comments;this.sections=sections;}
 public record Submission(long evaluation,boolean held){}
 public Submission post(long actor,long resource,long revision,Long base,String title,String body,boolean edit){var check=risks.check("POST",title,body);long id=risks.record(actor,"POST",resource,revision,base,title,body,check);boolean held=check.result().disposition().equals("HOLD");if(held)risks.holdPost(resource,revision,edit);return new Submission(id,held);}
 public Submission comment(long actor,long comment,long revision,Long base,String body,boolean edit){var check=risks.check("COMMENT","",body);long id=risks.record(actor,"COMMENT",comment,revision,base,"",body,check);boolean held=check.result().disposition().equals("HOLD");if(held)risks.holdComment(comment,revision,edit);return new Submission(id,held);}
 public PostView postReceipt(long actor,long evaluation){
  var e=risks.get(evaluation,false);risks.requireAuthor(actor,e);if(!e.get("target_kind").equals("POST"))throw ApiException.missing();long resource=number(e.get("resource_id")),revision=number(e.get("resource_revision_id"));posts.own(actor,resource);String state=risks.submissionState(e);
  if(Set.of("PUBLISHED","WARN").contains(state))return posts.writtenRevision(new Grantee(actor,true,sql.has(actor,"community:post:pin")),resource,revision).withRisk(state,sid(evaluation));
  var source=posts.source(posts.revision(resource,revision),false);var location=posts.locate(resource);var section=sections.find(location.sectionId());var owner=sql.row("SELECT nickname,avatar_path FROM sys_users WHERE id=?",actor);
  return new PostView(sid(resource),"POST",new SectionRef(sid(section.id()),sid(section.parentId()),section.code(),section.name()),sid(revision),source.title(),source.body(),null,source.sourceFormat(),source.formatPolicyId(),source.releaseMethod(),source.references(),person(sid(actor),(String)owner.get("nickname"),(String)owner.get("avatar_path")),null,null,null,0,0,0,false,false,false,false,0,new PostCapabilities(false,false,false),source.topics(),state,sid(evaluation));
 }
 public CommentView commentReceipt(long actor,long evaluation){
  var e=risks.get(evaluation,false);risks.requireAuthor(actor,e);if(!e.get("target_kind").equals("COMMENT"))throw ApiException.missing();long comment=number(e.get("comment_id")),revision=number(e.get("comment_revision_id"));var location=comments.locate(comment);if(location.authorId()!=actor)throw ApiException.missing();posts.locatePublic(location.resourceId());String state=risks.submissionState(e);
  if(Set.of("PUBLISHED","WARN").contains(state))return comments.writtenRevision(new CommunityCommentRepository.Viewer(actor,true,posts.commentsWritable(location.resourceId())),comment,revision).withRisk(state,sid(evaluation));
  var v=sql.row("SELECT v.*,c.root_comment_id,c.parent_comment_id,c.lock_version,c.created_at floor_created_at,u.nickname,u.avatar_path FROM community_comment_revisions v JOIN community_comments c ON c.id=v.comment_id JOIN sys_users u ON u.id=c.user_id WHERE v.comment_id=? AND v.id=? AND c.user_id=?",comment,revision,actor);
  return new CommentView(sid(comment),sid(location.resourceId()),sid(v.get("root_comment_id")),sid(v.get("parent_comment_id")),sid(revision),person(sid(actor),(String)v.get("nickname"),(String)v.get("avatar_path")),(String)v.get("body"),"PRIVATE_PENDING","PLAIN_TEXT",sid(v.get("format_policy_id")),utc(v.get("floor_created_at")),null,0,((Number)v.get("lock_version")).intValue(),new CommentCapabilities(false,false,false),state,sid(evaluation),null);
 }
}
