package cn.tcm.platform;
import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.community.api.CommunityDtos.PostCreate;
import cn.tcm.platform.community.application.*;
import cn.tcm.platform.operations.infrastructure.NotificationRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
@SpringBootTest(properties={"tcm.jobs.enabled=false","tcm.governance.reminders-enabled=false"})
class CommunityRiskConcurrencyTest {
 @Autowired ContentSupport sql;@Autowired CommunityPostService posts;@Autowired CommunityRiskPolicyService policies;@Autowired CommunityRiskReviewService reviews;@Autowired CommunityRiskReadService reads;@Autowired ObjectMapper json;
 @SpyBean NotificationRepository notices;
 long admin,prior;String phrase;
 long account(String role){long id=sql.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','G3 race')","g3_race_"+UUID.randomUUID());sql.db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code=?",id,role);return id;}
 @BeforeEach void policy(){admin=account("ADMIN");prior=Long.parseLong(policies.head(admin).get("policyId").toString());phrase="race-"+UUID.randomUUID();var rule=Map.ofEntries(Map.entry("id","race"),Map.entry("enabled",true),Map.entry("theme","ORDINARY"),Map.entry("targets",List.of("POST")),Map.entry("field","BODY"),Map.entry("any",List.of(phrase)),Map.entry("all",List.of()),Map.entry("exceptions",List.of()),Map.entry("action","HOLD"),Map.entry("reviewClass","ORDINARY"),Map.entry("message","Synthetic race"));var p=policies.create(admin,UUID.randomUUID().toString(),json.valueToTree(Map.of("schemaVersion",1,"rules",List.of(rule))),"Synthetic concurrency policy");policies.activate(admin,UUID.randomUUID().toString(),Long.parseLong(p.get("policyId").toString()),((Number)policies.head(admin).get("lockVersion")).intValue(),"Synthetic policy start");}
 @AfterEach void restore(){reset(notices);if(prior>0)policies.activate(admin,UUID.randomUUID().toString(),prior,((Number)policies.head(admin).get("lockVersion")).intValue(),"Restore pre-test policy");}
 record Fixture(long author,long resource,long revision,long evaluation){}
 Fixture fixture(){long author=account("LEARNER");String section=sql.db.queryForObject("SELECT CAST(id AS CHAR) FROM community_sections WHERE code='purpose-discussion'",String.class);var p=posts.create(author,UUID.randomUUID().toString(),new PostCreate(section,"G3 committed race",phrase,"PLAIN_TEXT",null));return new Fixture(author,Long.parseLong(p.id()),Long.parseLong(p.revisionId()),Long.parseLong(p.riskEvaluationId()));}
 CommunityRiskReviewService.DecisionInput input(String action){return new CommunityRiskReviewService.DecisionInput(0,0,action,"Independent inspection",true);}
 @Test void opposingActionsCommitOneAndKeepOriginalBody()throws Exception{var f=fixture();long a=account("COMMUNITY_MODERATOR"),b=account("COMMUNITY_MODERATOR");var pool=Executors.newFixedThreadPool(2);var start=new CountDownLatch(1);try{var x=pool.submit(()->attempt(start,a,f.evaluation(),"RELEASE"));var y=pool.submit(()->attempt(start,b,f.evaluation(),"RETURN"));start.countDown();assertThat(List.of(x.get(30,TimeUnit.SECONDS),y.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);assertThat(sql.count("SELECT COUNT(*) FROM community_risk_events WHERE evaluation_id=? AND event_type IN ('RELEASED','RETURNED')",f.evaluation())).isEqualTo(1);assertThat(sql.count("SELECT COUNT(*) FROM user_notifications WHERE user_id=? AND kind='COMMUNITY_RISK_RESULT'",f.author())).isEqualTo(1);assertThat(sql.row("SELECT body FROM content_revisions WHERE id=?",f.revision()).get("body")).isEqualTo(phrase);}finally{pool.shutdownNow();}}
 int attempt(CountDownLatch start,long actor,long id,String action)throws Exception{start.await();try{reviews.decide(actor,id,UUID.randomUUID().toString(),input(action));return 200;}catch(ApiException e){return e.status;}}
 @Test void notificationFailureRollsBackPublicationEventsAndReceiptThenReplayChecksCurrentRole(){var f=fixture();long actor=account("COMMUNITY_MODERATOR");String key=UUID.randomUUID().toString();doThrow(new IllegalStateException("Injected notice failure")).when(notices).send(eq(f.author()),anyString(),eq("COMMUNITY_RISK_RESULT"),anyString(),anyString(),anyString(),anyLong(),any());assertThatThrownBy(()->reviews.decide(actor,f.evaluation(),key,input("RELEASE"))).isInstanceOf(IllegalStateException.class);assertThat(sql.row("SELECT status FROM community_risk_evaluations WHERE id=?",f.evaluation()).get("status")).isEqualTo("HELD");assertThat(sql.row("SELECT published_revision_id FROM content_resources WHERE id=?",f.resource()).get("published_revision_id")).isNull();assertThat(sql.count("SELECT COUNT(*) FROM community_write_receipts WHERE actor_id=?",actor)).isZero();assertThat(sql.count("SELECT COUNT(*) FROM community_risk_events WHERE evaluation_id=? AND event_type='RELEASED'",f.evaluation())).isZero();reset(notices);var result=reviews.decide(actor,f.evaluation(),key,input("RELEASE"));assertThat(reviews.decide(actor,f.evaluation(),key,input("RELEASE")).get("id")).isEqualTo(result.get("id"));sql.db.update("DELETE FROM sys_user_roles WHERE user_id=?",actor);assertThatThrownBy(()->reviews.decide(actor,f.evaluation(),key,input("RELEASE"))).isInstanceOf(ApiException.class).extracting(e->((ApiException)e).status).isEqualTo(403);}
}
