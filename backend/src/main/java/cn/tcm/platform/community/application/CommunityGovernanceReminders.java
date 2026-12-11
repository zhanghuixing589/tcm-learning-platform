package cn.tcm.platform.community.application;

import cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository;
import cn.tcm.platform.operations.infrastructure.NotificationRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import static cn.tcm.platform.content.ContentSupport.*;

/** Reminder only: missing reviewers and deadlines never change the decision or visibility. */
@Service @ConditionalOnProperty(name="tcm.governance.reminders-enabled",havingValue="true",matchIfMissing=true)
public class CommunityGovernanceReminders {
 private final CommunityWorkflowRepository repository;private final CommunityCaseLocks locks;private final NotificationRepository notices;private final GovernanceClock clock;private final TransactionTemplate tx;
 public CommunityGovernanceReminders(CommunityWorkflowRepository repository,CommunityCaseLocks locks,NotificationRepository notices,GovernanceClock clock,PlatformTransactionManager tx){this.repository=repository;this.locks=locks;this.notices=notices;this.clock=clock;this.tx=new TransactionTemplate(tx);}
 @Scheduled(fixedDelayString="${tcm.governance.reminder-delay-ms:60000}")
 public void run(){for(String table:List.of("community_appeals","community_appeal_intake_requests","community_correction_requests"))for(var candidate:repository.pending(table,clock.now()))remind(table,number(candidate.get("id")),number(candidate.get("case_id")));}
 public void remind(String table,long requestId,long caseId){
  var located=locks.locate(caseId);String permission=table.equals("community_correction_requests")?CommunityDecisionService.MANAGE:CommunityDecisionService.APPEAL;
  var handlers=repository.handlers(caseId,located.author(),permission);var participants=new TreeSet<>(located.participants());participants.addAll(handlers);
  var target=new CommunityCaseLocks.Target(located.id(),located.resource(),located.section(),located.resourceOwner(),located.author(),located.comment(),located.revision(),Set.copyOf(participants));
  tx.executeWithoutResult(status->{
   repository.lockParticipants(participants);locks.lock(target);var r=repository.request(table,requestId,true);var due=GovernanceClock.instant(r.get("review_due_at"));
   if(!Set.of("PENDING","DEFERRED").contains(r.get("status"))||r.get("reminded_at")!=null||due==null||clock.now().isBefore(due))return;
   // Revalidate permissions after locking; new assignees are picked up on the next tick.
   var eligible=repository.handlers(caseId,target.author(),permission).stream().filter(handlers::contains).toList();
   if(eligible.isEmpty()){repository.event(caseId,null,"NO_ELIGIBLE_REVIEWER","no-reviewer:"+table+":"+requestId,null,null,null,null,map("requestId",sid(requestId),"requestKind",table),clock.now());return;}
   for(long recipient:eligible)notices.send(recipient,"gov:reminder:"+table+":"+requestId,"COMMUNITY_REVIEW_REMINDER","社区案件待处理提醒","已达到已配置工作日历的内部处理目标，请核对待办。","/community/governance/cases/"+caseId,target.resource(),clock.now());
   repository.reminded(table,requestId,clock.now());repository.event(caseId,null,"REVIEW_REMINDER_SENT","reminder:"+table+":"+requestId,null,null,null,null,map("recipientCount",eligible.size(),"requestKind",table,"requestId",sid(requestId)),clock.now());
  });
 }
}
