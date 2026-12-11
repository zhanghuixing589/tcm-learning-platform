package cn.tcm.platform.community.application;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.common.PageResult;
import cn.tcm.platform.community.api.CommunityReportDtos.ReportInput;
import cn.tcm.platform.community.infrastructure.*;
import cn.tcm.platform.content.ContentSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

@Service
public class CommunityReportService {
 private final CommunityCircleRepository circles;
 private final CommunityPostRepository posts;
 private final CommunityCommentRepository comments;
 private final CommunitySectionRepository sections;
 private final CommunitySectionService permissions;
 private final CommunityWriteGuard writes;
 private final CommunityGovernanceRepository reports;
 private final CommunityCorrectionService corrections;
 public CommunityReportService(CommunityCircleRepository circles,CommunityPostRepository posts,CommunityCommentRepository comments,CommunitySectionRepository sections,
  CommunitySectionService permissions,CommunityWriteGuard writes,CommunityGovernanceRepository reports,CommunityCorrectionService corrections) {
  this.circles=circles;this.posts=posts;this.comments=comments;this.sections=sections;this.permissions=permissions;this.writes=writes;this.reports=reports;this.corrections=corrections;
 }
 public Map<String,Object> receive(long actor,String key,ReportInput input) {
  permissions.requireActive(actor);boolean comment="COMMENT".equals(input.targetKind());
  if(!comment&&!"RESOURCE".equals(input.targetKind()))throw ApiException.invalid("举报目标类型无效");
  if(input.description()!=null&&input.description().indexOf(0)>=0)throw ApiException.invalid("举报说明包含无效字符");
  long target=id(input.targetId()),revision=id(input.observedRevisionId());String description=text(input.description(),2000,false);
  var location=comment?comments.locate(target):null;
  var post=posts.locatePublic(comment?location.resourceId():target);
  var participants=new TreeSet<Long>();participants.add(post.ownerId());if(comment)participants.add(location.authorId());
  String hash=CommunitySourceHash.canonical(map("targetKind",input.targetKind(),"targetId",sid(target),"observedRevisionId",sid(revision),"reasonCode",input.reasonCode(),"description",description));
  // Reporting is not publishing and must not consume post/comment publishing quotas.
  return writes.executeLocked(actor,participants,"COMMUNITY_REPORT",key,hash,null,()->permissions.requireActive(actor),gate->{
   circles.lockResource(post.id(),false);sections.lockHierarchy(post.sectionId());var locked=posts.lock(post);if(!posts.isPublic(locked))throw ApiException.missing();
   Long current=locked.publishedRevisionId();
   if(comment){var c=comments.lock(location);if(!comments.isPublic(c))throw ApiException.missing();current=c.publishedRevisionId();}
   if(!Objects.equals(current,revision))throw ApiException.conflict("公开版本已变化，请重新核对举报目标");
   long caseId=reports.caseFor(comment,target,revision);
   long report=reports.receive(actor,comment,target,revision,caseId,input.reasonCode(),description);
   corrections.receivedAfterDecision(actor,caseId,report,input.reasonCode(),description);
   return new CommunityWriteGuard.Result("COMMUNITY_REPORT",report,201);
  },result->{
   // Replayed commands must not bypass current target availability.
   posts.locatePublic(post.id());
   if(comment){var c=comments.lock(location);if(!comments.isPublic(c))throw ApiException.missing();}
   return reports.own(actor,result.id());
  });
 }
 @Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
 public Map<String,Object> own(long actor,long report){permissions.requireActive(actor);return reports.own(actor,report);}
 @Transactional(readOnly=true,isolation=Isolation.READ_COMMITTED)
 public PageResult<Map<String,Object>> mine(long actor,String status,int page,int size){
  permissions.requireActive(actor);String filter=filter(status,Set.of("PENDING","PROCESSING","RESOLVED","REJECTED"));return reports.ownList(actor,filter,page,size);
 }
 static String filter(String status,Set<String> allowed){if(status==null||status.equals("ALL"))return null;if(!allowed.contains(status))throw ApiException.invalid("筛选状态无效");return status;}
}
