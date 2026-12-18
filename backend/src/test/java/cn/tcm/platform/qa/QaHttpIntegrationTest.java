package cn.tcm.platform.qa;

import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.qa.application.QaSessions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties="tcm.jobs.enabled=false")
@AutoConfigureMockMvc
class QaHttpIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ContentSupport data;
    @Autowired QaSessions sessions;

    @Test void concurrentReplayAndPrivateStream()throws Exception{
        assertThat(data.db.queryForObject("SELECT DATABASE()",String.class)).matches("qa_q0_[a-f0-9]{32}");
        long actor=data.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','synthetic')","q3_"+UUID.randomUUID().toString().substring(0,12));
        long other=data.insert("INSERT INTO sys_users(username,password_hash,nickname) VALUES(?,'unused','synthetic')","q3_"+UUID.randomUUID().toString().substring(0,12));
        var pool=Executors.newFixedThreadPool(2);
        try{
            for(long a:new long[]{actor,other})
                data.db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",a);
            long session=Long.parseLong(sessions.create(actor,"测试"));
            var gate=new CyclicBarrier(2);
            String key=UUID.randomUUID().toString();
            Callable<QaSessions.Submitted> task=()->{
                gate.await(10,TimeUnit.SECONDS);
                return sessions.submit(actor,session,key,"无关测试");
            };
            var x=pool.submit(task);var y=pool.submit(task);
            var message=x.get(15,TimeUnit.SECONDS);
            assertThat(y.get(15,TimeUnit.SECONDS)).isEqualTo(message);
            assertThat(sessions.history(actor,session)).hasSize(2);
            String path="/api/v1/qa/messages/"+message.assistantMessageId();
            String owner=Long.toString(actor);
            mvc.perform(post(path+"/feedback").with(user(""+other)).contentType("application/json")
                .content("{\"rating\":\"HELPFUL\"}")).andExpect(status().isNotFound());
            mvc.perform(post(path+"/saved").with(user(""+other)).contentType("application/json")
                .content("{\"saved\":true}")).andExpect(status().isNotFound());
            mvc.perform(post(path+"/saved").with(user(owner)).contentType("application/json")
                .content("{\"saved\":\"false\"}")).andExpect(status().isBadRequest());
            mvc.perform(get(path+"/stream")).andExpect(status().isUnauthorized());
            mvc.perform(get(path+"/stream").with(user(""+other))).andExpect(status().isNotFound());
            mvc.perform(post(path+"/stop").with(user(""+other))).andExpect(status().isNotFound());
            mvc.perform(post("/api/v1/qa/sessions/"+session+"/messages").with(user(owner))
                .contentType("application/json").content("{}")).andExpect(status().isBadRequest());
            var response=mvc.perform(get(path+"/stream").with(user(owner))).andExpect(status().isOk()).andReturn().getResponse();
            assertThat(response.getContentAsString()).contains("event: meta","event: done","REFUSED");
            mvc.perform(get(path+"/stream").with(user(owner))).andExpect(status().isConflict());
        }finally{
            pool.shutdownNow();
            data.db.update("DELETE r FROM qa_runs r JOIN qa_messages a ON a.id=r.assistant_message_id JOIN qa_sessions s ON s.id=a.session_id WHERE s.user_id=?",actor);
            for(String role:new String[]{"ASSISTANT","USER"})
                data.db.update("DELETE a FROM qa_messages a JOIN qa_sessions s ON s.id=a.session_id WHERE s.user_id=? AND a.role=?",actor,role);
            data.db.update("DELETE FROM qa_sessions WHERE user_id=?",actor);
            data.db.update("DELETE FROM sys_user_roles WHERE user_id IN (?,?)",actor,other);
            data.db.update("DELETE FROM sys_users WHERE id IN (?,?)",actor,other);
        }
    }
}
