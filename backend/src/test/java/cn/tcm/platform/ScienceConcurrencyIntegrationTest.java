package cn.tcm.platform;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@Transactional(propagation=Propagation.NOT_SUPPORTED)
class ScienceConcurrencyIntegrationTest extends ScienceWorkflowFixtures {
    @Autowired PlatformTransactionManager transactions;
    private int[] race(Callable<Integer> first,Callable<Integer> second)throws Exception{
        var pool=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);
        try{var a=pool.submit(()->{gate.await();return first.call();});var b=pool.submit(()->{gate.await();return second.call();});gate.countDown();return new int[]{a.get(40,TimeUnit.SECONDS),b.get(40,TimeUnit.SECONDS)};}finally{pool.shutdownNow();}
    }
    @Test void competingClaimsAndPublishCommandsProduceOneDecisionEvent()throws Exception{
        var fixture=new TransactionTemplate(transactions).execute(status->{try{var owner=user("CONTRIBUTOR");var a=user("CONTENT_OPERATOR");var b=user("CONTENT_OPERATOR");var r=submit(owner,ready(owner,"中医历史文化与人物介绍"));return new Object[]{owner,a,b,r};}catch(Exception e){throw new RuntimeException(e);}});
        var owner=(User)fixture[0];var a=(User)fixture[1];var b=(User)fixture[2];var r=(com.fasterxml.jackson.databind.JsonNode)fixture[3];String task=task(r,"OPERATIONS");String path="/api/v1/reviews/"+task+"/claim";byte[] body=json.writeValueAsBytes(Map.of("lockVersion",0));
        var statuses=race(()->mvc.perform(as(a,org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).contentType("application/json").content(body))).andReturn().getResponse().getStatus(),()->mvc.perform(as(b,org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path).contentType("application/json").content(body))).andReturn().getResponse().getStatus());
        assertThat(statuses).containsExactlyInAnyOrder(200,409);var winner=statuses[0]==200?a:b;
        assertThat(db.queryForObject("SELECT COUNT(*) FROM review_events WHERE review_task_id=? AND action='CLAIM'",Long.class,Long.parseLong(task))).isEqualTo(1);
        risk(winner,current(owner,r),"LOW",200);decide(winner,task,"APPROVED",200);r=current(owner,r);String publication="/api/v1/science/resources/"+r.path("id").asText()+"/publish";byte[] command=json.writeValueAsBytes(Map.of("revisionId",r.path("revisionId").asText(),"lockVersion",r.path("lockVersion").asInt()));
        assertThat(race(()->mvc.perform(as(a,org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(publication).contentType("application/json").content(command))).andReturn().getResponse().getStatus(),()->mvc.perform(as(b,org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(publication).contentType("application/json").content(command))).andReturn().getResponse().getStatus())).containsExactlyInAnyOrder(200,409);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM science_publication_events WHERE resource_id=? AND action='PUBLISH'",Long.class,r.path("id").asLong())).isEqualTo(1);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM user_notifications WHERE science_resource_id=? AND kind='SCIENCE_PUBLISHED'",Long.class,r.path("id").asLong())).isEqualTo(1);
    }
}
