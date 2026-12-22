package cn.tcm.platform.community.application;

import cn.tcm.platform.messaging.application.Mentions;
import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.community.infrastructure.CommunityCommentRepository;
import cn.tcm.platform.community.infrastructure.CommunityCommentRepository.Location;
import cn.tcm.platform.community.infrastructure.CommunityCommentRepository.LockedComment;
import cn.tcm.platform.community.infrastructure.CommunityCommentRepository.Viewer;
import cn.tcm.platform.community.infrastructure.CommunityPostRepository;
import cn.tcm.platform.community.infrastructure.CommunityPostRepository.Target;
import cn.tcm.platform.community.infrastructure.CommunitySectionRepository;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.Objects;
import java.util.TreeSet;

import static cn.tcm.platform.community.api.CommunityDtos.*;
import static cn.tcm.platform.community.application.CommunitySectionService.POST;
import static cn.tcm.platform.community.application.CommunitySectionService.requireVersion;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class CommunityCommentService {
    private final CommunityCommentRepository comments;
    private final CommunityPostRepository posts;
    private final CommunitySectionRepository sections;
    private final CommunitySectionService permissions;
    private final CommunityWriteGuard writes;
    private final CommunityTextValidator validator;
    private final ContentSupport sql;
    private final CommunityRiskSubmissionService risks;
    private final cn.tcm.platform.community.infrastructure.CommunityCircleRepository circles;

    public CommunityCommentService(CommunityCommentRepository comments, CommunityPostRepository posts,
                                   CommunitySectionRepository sections, CommunitySectionService permissions,
                                   CommunityWriteGuard writes, CommunityTextValidator validator, ContentSupport sql,CommunityRiskSubmissionService risks,cn.tcm.platform.community.infrastructure.CommunityCircleRepository circles) {
        this.circles=circles;
        this.risks=risks;
        this.comments = comments;
        this.posts = posts;
        this.sections = sections;
        this.permissions = permissions;
        this.writes = writes;
        this.validator = validator;
        this.sql = sql;
    }

    @Transactional(readOnly = true)
    public PageResult<CommentView> list(long actor, long resource, Long rootId, int page, int size) {
        permissions.requireActive(actor);
        int offset = PageResult.offset(page, size);
        Viewer viewer = publicViewer(actor, resource);
        if (rootId != null) {
            Location root = comments.locate(rootId);
            if (root.resourceId() != resource || root.rootId() != null || root.parentId() != null||sql.count("SELECT COUNT(*) FROM community_comments WHERE id=? AND public_floor=1",rootId)!=1) throw ApiException.missing();
        }
        return comments.list(viewer, resource, rootId, page, size, offset);
    }

    @Transactional(readOnly = true)
    public java.util.Map<String,Object> position(long actor, long resource, long comment) {
        permissions.requireActive(actor);
        Viewer viewer = publicViewer(actor,resource);
        Location item = comments.locate(comment);
        if (item.resourceId()!=resource || sql.count("SELECT COUNT(*) FROM community_comments WHERE id=? AND public_floor=1",comment)!=1
                || !"VISIBLE".equals(comments.view(viewer,comment).displayState())) throw ApiException.missing();
        long root = item.rootId()==null ? comment : item.rootId();
        return map("rootId",Long.toString(root),"rootPage",comments.pageOf(resource,root),
            "replyPage",root==comment ? null : comments.pageOf(resource,comment));
    }

    public CommentView create(long actor, long resource, String key, CommentCreate input) {
        permissions.requireActive(actor);
        sql.require(actor, POST);
        String body = CommunityTextValidator.lf(input.body());
        Long rootId = input.rootCommentId() == null ? null : id(input.rootCommentId());
        Long parentId = input.replyToCommentId() == null ? null : id(input.replyToCommentId());
        if ((rootId == null) != (parentId == null)) throw ApiException.invalid("回复必须同时指定根评论及回复对象");
        Target target = posts.locatePublic(resource);
        Location root = rootId == null ? null : comments.locateReplyTarget(rootId);
        Location parent = parentId == null || parentId.equals(rootId) ? root : comments.locateReplyTarget(parentId);
        var participants = new TreeSet<Long>();
        participants.add(target.ownerId());
        if (root != null) {
            participants.add(root.authorId());
            participants.add(parent.authorId());
        }
        String hash = CommunitySourceHash.canonical(map("body", body, "rootCommentId", sid(rootId), "replyToCommentId", sid(parentId)));
        return writes.executeLocked(actor, participants, "COMMENT_CREATE:" + resource, key, Mentions.hash(hash,input.mentions()), "COMMENT_CREATE",
                () -> sql.require(actor, POST), gate -> {
                    lockWritablePost(target);
                    if (root != null) lockAndValidateReply(resource, root, parent);
                    cn.tcm.platform.messaging.infrastructure.BlockRelations.requireInteraction(
                            sql.db, actor, parent == null ? target.ownerId() : parent.authorId());
                    var policy = gate.policy();
                    String source = validator.comment(body, policy);
                    gate.charge();
                    long comment = comments.create(resource, actor, rootId, parentId);
                    long revision = comments.freeze(comment, 1, null, source, policy.id(), actor);
                    Mentions.save(sql,actor,"COMMENT",comment,revision,source,input.mentions());
                    var risk=risks.comment(actor,comment,revision,null,source,false);
                    if(risk.held())return new CommunityWriteGuard.Result("RISK_COMMENT",risk.evaluation(),201);
                    comments.publish(comment, revision, false);
                    comments.refreshReplyTime(resource);
                    sql.audit(actor, "COMMENT_PUBLISHED", "COMMENT", comment);
                    return new CommunityWriteGuard.Result("RISK_COMMENT", risk.evaluation(), 201);
                }, result -> result.kind().equals("RISK_COMMENT")?risks.commentReceipt(actor,result.id()):comments.view(publicViewer(actor, resource), result.id()));
    }

    private void lockAndValidateReply(long resource, Location root, Location parent) {
        if (root.resourceId() != resource || parent.resourceId() != resource || root.rootId() != null || root.parentId() != null
                || (root.id() != parent.id() && !Long.valueOf(root.id()).equals(parent.rootId()))) {
            throw ApiException.invalid("回复对象必须属于同一帖子和评论串");
        }
        LockedComment lockedParent;
        if (root.id() == parent.id()) {
            lockedParent = comments.lock(root);
        } else if (root.id() < parent.id()) {
            comments.lock(root);
            lockedParent = comments.lock(parent);
        } else {
            lockedParent = comments.lock(parent);
            comments.lock(root);
        }
        if (!comments.isPublic(lockedParent)) throw ApiException.conflict("回复对象当前不可回复");
    }

    public CommentView revise(long actor, long id, String key, CommentEdit input) {
        long base = id(input.baseRevisionId());
        String body = CommunityTextValidator.lf(input.body());
        Location located = comments.locate(id);
        Target target = posts.locate(located.resourceId());
        long recipient = located.parentId() == null ? target.ownerId() : comments.locate(located.parentId()).authorId();
        String hash = CommunitySourceHash.canonical(map("baseRevisionId", Long.toString(base), "lockVersion", input.lockVersion(), "body", body));
        return writes.executeLocked(actor, List.of(target.ownerId(), recipient), "COMMENT_REVISE:" + id, key, Mentions.hash(hash,input.mentions()), "PUBLIC_EDIT",
                () -> {
                    requireAuthor(actor, located);
                    sql.require(actor, POST);
                }, gate -> {
                    lockWritablePost(target);
                    cn.tcm.platform.messaging.infrastructure.BlockRelations.requireInteraction(sql.db,actor,recipient);
                    LockedComment comment = comments.lock(located);
                    var candidate=sql.row("SELECT c.candidate_revision_id,v.revision_state FROM community_comments c LEFT JOIN community_comment_revisions v ON v.id=c.candidate_revision_id AND v.comment_id=c.id WHERE c.id=?",id);
                    boolean draftCandidate=candidate.get("candidate_revision_id")!=null&&"DRAFT".equals(candidate.get("revision_state"));
                    if(candidate.get("candidate_revision_id")!=null&&!draftCandidate)throw ApiException.conflict("已有冻结候选，请先核对或撤回");
                    requireVersion(comment.lockVersion(), input.lockVersion());
                    var latest=sql.row("SELECT id,revision_state FROM community_comment_revisions WHERE comment_id=? ORDER BY version_no DESC LIMIT 1 FOR UPDATE",id);
                    boolean resubmit=Set.of("REJECTED","WITHDRAWN").contains(latest.get("revision_state"));
                    if(!comments.isPublic(comment)&&!(resubmit&&comment.status().equals("VISIBLE")&&comment.publishedRevisionId()==null))throw ApiException.conflict("当前评论不能编辑");
                    if((number(latest.get("id"))!=base&&!(draftCandidate&&Objects.equals(latest.get("id"),candidate.get("candidate_revision_id"))))||!resubmit&&!Long.valueOf(base).equals(comment.publishedRevisionId()))throw ApiException.conflict("修订基于过期版本，请刷新后重试");
                    if(draftCandidate)sql.db.update("UPDATE community_comment_revisions SET revision_state='WITHDRAWN' WHERE comment_id=? AND id=? AND revision_state='DRAFT'",id,candidate.get("candidate_revision_id"));
                    var policy = gate.policy();
                    String source = validator.comment(body, policy);
                    int version = comments.nextVersion(id);
                    gate.charge();
                    long revision = comments.freeze(id, version, base, source, policy.id(), actor);
                    Mentions.save(sql,actor,"COMMENT",id,revision,source,input.mentions());
                    var risk=risks.comment(actor,id,revision,comment.publishedRevisionId(),source,true);
                    if(risk.held())return new CommunityWriteGuard.Result("RISK_COMMENT",risk.evaluation(),201);
                    comments.publish(id, revision, true);
                    sql.audit(actor, "COMMENT_REVISED", "COMMENT", id);
                    return new CommunityWriteGuard.Result("RISK_COMMENT", risk.evaluation(), 201);
                }, result -> result.kind().equals("RISK_COMMENT")?risks.commentReceipt(actor,result.id()):comments.writtenRevision(publicViewer(actor, located.resourceId()), id, result.id()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CommentView delete(long actor, long id, int version) {
        if (version < 0) throw ApiException.invalid("锁版本无效");
        Location located = comments.locate(id);
        permissions.lockActive(actor);
        requireAuthor(actor, located);
        sql.require(actor, POST);
        Target target = posts.locate(located.resourceId());
        circles.lockResource(target.id(),false);
        sections.lockHierarchy(target.sectionId());
        posts.lock(target);
        LockedComment comment = comments.lock(located);
        if (!"DELETED".equals(comment.status())) {
            requireVersion(comment.lockVersion(), version);
            sql.db.queryForList("SELECT id FROM community_risk_evaluations WHERE comment_id=? AND active=1 ORDER BY id FOR UPDATE",id);
            sql.db.update("INSERT INTO community_risk_events(evaluation_id,actor_id,event_type,reason,payload) SELECT id,?,'WITHDRAWN','Author deleted comment',JSON_OBJECT() FROM community_risk_evaluations WHERE comment_id=? AND active=1 AND status IN ('HELD','WAITING_PROFESSIONAL','WARN_PENDING')",actor,id);
            sql.db.update("UPDATE community_risk_evaluations SET status='WITHDRAWN',lock_version=lock_version+1 WHERE comment_id=? AND active=1 AND status IN ('HELD','WAITING_PROFESSIONAL','WARN_PENDING')",id);
            sql.db.update("UPDATE community_comment_revisions SET revision_state='WITHDRAWN' WHERE comment_id=? AND revision_state='IN_REVIEW'",id);
            comments.delete(id);
            comments.refreshReplyTime(located.resourceId());
            sql.audit(actor, "COMMENT_DELETED", "COMMENT", id);
        }
        return comments.view(new Viewer(actor, true, false), id);
    }

    private static void requireAuthor(long actor, Location comment) {
        if (actor != comment.authorId()) throw ApiException.missing();
    }

    private void lockWritablePost(Target target) {
        circles.lockResource(target.id(),true);
        var hierarchy = sections.lockHierarchy(target.sectionId());
        var post = posts.lock(target);
        if (!posts.isPublic(post)) throw ApiException.missing();
        hierarchy.requireWritable();
        if (!post.commentsEnabled()) throw ApiException.conflict("当前帖子已关闭评论");
    }

    private Viewer publicViewer(long actor, long resource) {
        return new Viewer(actor, sql.has(actor, POST), posts.commentsWritable(resource));
    }
}
