package cn.tcm.platform;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.api.CommunityDtos.PostCreate;
import cn.tcm.platform.community.api.CommunityReportDtos.ReportInput;
import cn.tcm.platform.community.api.CommunityWorkflowDtos.*;
import cn.tcm.platform.community.application.*;
import cn.tcm.platform.community.infrastructure.CommunityWorkflowRepository;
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

@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.governance.reminders-enabled=false"})
class CommunityDecisionConcurrencyTest {
 @Autowired ContentSupport sql;@Autowired JdbcTemplate db;@Autowired CommunityPostService posts;@Autowired CommunityReportService reports;@Autowired CommunityDecisionService decisions;@Autowired CommunityAppealService appeals;
 @SpyBean CommunityWorkflowRepository repository;
 long account(String role){long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','G2 concurrency')","g2_race_"+UUID.randomUUID());db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;}
 record Fixture(long id,long author,long reporter){}
 Fixture fixture(){long author=account("LEARNER"),reporter=account("LEARNER");String section=db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);var p=posts.create(author,UUID.randomUUID().toString(),new PostCreate(section,"G2 race","Public fixture","MARKDOWN",null));long id=Long.parseLong(reports.receive(reporter,UUID.randomUUID().toString(),new ReportInput("RESOURCE",p.id(),p.revisionId(),"OTHER","Fixture evidence")).get("caseId").toString());return new Fixture(id,author,reporter);}
 DecisionInput input(String action){return new DecisionInput(0,action,action.equals("HIDE")?"VERSION":"NONE","ORDINARY","Ordinary risk inspected","OTHER","Public result","Private facts","Rule snapshot",true);}
 @Test void opposingConcurrentDecisionsCommitOnlyOne()throws Exception{
  var f=fixture();long a=account("COMMUNITY_MODERATOR"),b=account("COMMUNITY_MODERATOR");var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
  try{var x=pool.submit(()->attempt(start,a,f.id(),"HIDE"));var y=pool.submit(()->attempt(start,b,f.id(),"DISMISS_REPORT"));start.countDown();assertThat(List.of(x.get(30,TimeUnit.SECONDS),y.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
   assertThat(sql.count("SELECT COUNT(*) FROM community_governance_decisions WHERE case_id=?",f.id())).isEqualTo(1);assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE kind IN ('COMMUNITY_DECISION','COMMUNITY_REPORT_RESULT') AND user_id IN (?,?)",f.author(),f.reporter())).isEqualTo(2);
  }finally{pool.shutdownNow();}
 }
 int attempt(CountDownLatch start,long actor,long id,String action)throws Exception{start.await();try{decisions.decide(actor,id,UUID.randomUUID().toString(),input(action));return 201;}catch(ApiException error){return error.status;}}
 @Test void rollbackAfterNotificationsLeavesNoDecisionRestrictionOrReceipt(){
  var f=fixture();long actor=account("COMMUNITY_MODERATOR");String key=UUID.randomUUID().toString();
  doThrow(new IllegalStateException("Injected after notifications")).when(repository).audit(eq(actor),eq("GOVERNANCE_DECISION"),anyString(),anyLong());
  try{assertThatThrownBy(()->decisions.decide(actor,f.id(),key,input("HIDE"))).isInstanceOf(IllegalStateException.class);
   for(String table:List.of("community_governance_decisions","community_content_restrictions","community_governance_events","community_moderation_actions"))assertThat(sql.count("SELECT COUNT(*) FROM "+table+" WHERE case_id=?",f.id())).isZero();
   assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE kind IN ('COMMUNITY_DECISION','COMMUNITY_REPORT_RESULT') AND user_id IN (?,?)",f.author(),f.reporter())).isZero();assertThat(sql.count("SELECT COUNT(*) FROM community_write_receipts WHERE actor_id=?",actor)).isZero();assertThat(sql.row("SELECT current_decision_id,lock_version FROM community_governance_cases WHERE id=?",f.id()).get("current_decision_id")).isNull();
  }finally{reset(repository);}
  var result=decisions.decide(actor,f.id(),key,input("HIDE"));assertThat(decisions.decide(actor,f.id(),key,input("HIDE")).get("id")).isEqualTo(result.get("id"));
  db.update("DELETE FROM sys_user_roles WHERE user_id=?",actor);assertThatThrownBy(()->decisions.decide(actor,f.id(),key,input("HIDE"))).isInstanceOf(ApiException.class).extracting(e->((ApiException)e).status).isEqualTo(403);
 }
 @Test void concurrentAuthorAppealsConsumeOneRound()throws Exception{
  var f=fixture();var d=decisions.decide(account("COMMUNITY_MODERATOR"),f.id(),UUID.randomUUID().toString(),input("HIDE"));var input=new RequestInput(1,d.get("id").toString(),"Please review","Evidence");var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);
  try{Callable<Integer> task=()->{start.await();try{appeals.submit(f.author(),f.id(),UUID.randomUUID().toString(),input,false);return 201;}catch(ApiException error){return error.status;}};var a=pool.submit(task);var b=pool.submit(task);start.countDown();assertThat(List.of(a.get(30,TimeUnit.SECONDS),b.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);assertThat(sql.count("SELECT COUNT(*) FROM community_appeals WHERE case_id=?",f.id())).isEqualTo(1);assertThat(sql.row("SELECT appeal_rounds FROM community_governance_cases WHERE id=?",f.id()).get("appeal_rounds")).isEqualTo(1);
  }finally{pool.shutdownNow();}
 }
}
