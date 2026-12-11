package cn.tcm.platform;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.api.CommunityDtos.PostCreate;
import cn.tcm.platform.community.api.CommunityReportDtos.ReportInput;
import cn.tcm.platform.community.application.CommunityPostService;
import cn.tcm.platform.community.application.CommunityReportService;
import cn.tcm.platform.community.infrastructure.CommunityGovernanceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Real committed transactions and concurrent calls, never a shared @Transactional test snapshot. */
@SpringBootTest(properties="tcm.jobs.enabled=false")
class CommunityReportConcurrencyTest {
 @Autowired ContentSupport sql; @Autowired JdbcTemplate db; @Autowired CommunityPostService posts; @Autowired CommunityReportService reports;
 @SpyBean CommunityGovernanceRepository repository;
 long account() {long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','Report concurrency')","report_race_"+UUID.randomUUID());db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",id);return id;}
 ReportInput target(long author) {
  String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);
  var post=posts.create(author,UUID.randomUUID().toString(),new PostCreate(section,"Report race","Public body","MARKDOWN",null));
  return new ReportInput("RESOURCE",post.id(),post.revisionId(),"OTHER","Only this test fixture");
 }
 @Test void simultaneousReportersShareOneCaseAndKeepIndependentMaterials()throws Exception {
  var input=target(account());long a=account(),b=account();var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
  try {
   var x=pool.submit(()->{start.await();return reports.receive(a,UUID.randomUUID().toString(),input);});
   var y=pool.submit(()->{start.await();return reports.receive(b,UUID.randomUUID().toString(),input);});start.countDown();
   var first=x.get(30,TimeUnit.SECONDS);var second=y.get(30,TimeUnit.SECONDS);
   assertThat(first.get("caseId")).isEqualTo(second.get("caseId"));assertThat(first.get("id")).isNotEqualTo(second.get("id"));
   assertThat(sql.count("SELECT COUNT(*) FROM community_reports WHERE case_id=?",first.get("caseId"))).isEqualTo(2);
  } finally {pool.shutdownNow();}
 }
 @Test void simultaneousSameKeyProducesOneReportEventAndReceipt()throws Exception {
  var input=target(account());long actor=account();String key=UUID.randomUUID().toString();var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
  try {
   Callable<Map<String,Object>> action=()->{start.await();return reports.receive(actor,key,input);};
   var x=pool.submit(action);var y=pool.submit(action);start.countDown();
   var first=x.get(30,TimeUnit.SECONDS);var second=y.get(30,TimeUnit.SECONDS);assertThat(first.get("id")).isEqualTo(second.get("id"));
   assertThat(sql.count("SELECT COUNT(*) FROM community_report_events WHERE report_id=?",first.get("id"))).isEqualTo(1);
   assertThat(sql.count("SELECT COUNT(*) FROM community_write_receipts WHERE actor_id=? AND operation='COMMUNITY_REPORT'",actor)).isEqualTo(1);
  } finally {pool.shutdownNow();}
 }
 @Test void failureAfterReceiptMaterialsRollsBackCaseReportEventAuditAndReplayReservation() {
  var input=target(account());long actor=account();String key=UUID.randomUUID().toString();
  doAnswer(inv->{inv.callRealMethod();throw new IllegalStateException("injected after all report writes");}).when(repository).receive(eq(actor),anyBoolean(),anyLong(),anyLong(),anyLong(),anyString(),nullable(String.class));
  try {
   assertThatThrownBy(()->reports.receive(actor,key,input)).isInstanceOf(IllegalStateException.class);
   assertThat(sql.count("SELECT COUNT(*) FROM community_reports WHERE reporter_id=?",actor)).isZero();
   assertThat(sql.count("SELECT COUNT(*) FROM community_governance_cases WHERE resource_id=?",input.targetId())).isZero();
   assertThat(sql.count("SELECT COUNT(*) FROM community_report_events WHERE actor_id=?",actor)).isZero();
   assertThat(sql.count("SELECT COUNT(*) FROM sys_audit_logs WHERE actor_id=?",actor)).isZero();
   assertThat(sql.count("SELECT COUNT(*) FROM community_write_receipts WHERE actor_id=?",actor)).isZero();
  } finally {reset(repository);}
  assertThat(reports.receive(actor,key,input).get("snapshotStatus")).isEqualTo("BOUND");
 }
}
