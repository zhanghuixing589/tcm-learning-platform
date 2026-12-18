package cn.tcm.platform.qa;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.knowledge.application.RagEligibility;
import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.infrastructure.GenerationClient;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.*;
import java.util.function.Consumer;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class QaGenerationIntegrationTest extends IndexBusinessFixture {
    @Autowired QaSessions sessions;
    @Autowired RetrievalService retrieval;
    @Autowired RagEligibility eligibility;
    @Autowired IndexReadFence fence;
    @Autowired QaGeneration actual;
    GenerationClient client;
    QaGeneration service;
    long session;
    @BeforeEach void setup(){
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",OWNER);
        session=Long.parseLong(sessions.create(OWNER,"测试"));
        client=mock(GenerationClient.class);
        service=new QaGeneration(new ContentSupport(db),sessions,manager,retrieval,eligibility,fence,client,json);
    }
    long submit(String q){return Long.parseLong(sessions.submit(OWNER,session,UUID.randomUUID().toString(),q).assistantMessageId());}
    void answer(String text,Runnable after){
        when(client.generate(anyMap(),any(),any())).thenAnswer(i->{
            Consumer<String> emit=i.getArgument(1);
            emit.accept(text);
            after.run();
            return new GenerationClient.Usage("synthetic",5,3);
        });
    }
    @Test void success(){
        long id=submit("固定名称");
        answer("合成测试 [C1]",()->{});
        var events=new ArrayList<String>();
        service.stream(OWNER,id,(k,v)->events.add(k));
        assertThat(events).containsExactly("meta","delta","citation","done");
        assertThat(service.stop(OWNER,id)).isEqualTo(service.result(OWNER,id));
        assertThat(scalar("SELECT input_tokens FROM qa_runs WHERE assistant_message_id=?",id)).isEqualTo(5);
        assertThatThrownBy(()->service.stream(OWNER,id,(k,v)->{})).isInstanceOf(ApiException.class);
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
        assertThat((List<?>)service.result(OWNER,id).get("citations")).isEmpty();
    }
    @Test void sceneFeedbackAndSaved(){
        var key=UUID.randomUUID().toString();
        var message=sessions.submit(OWNER,session,key,"这段是什么意思",REVISION);
        assertThatThrownBy(()->sessions.submit(OWNER,session,key,"这段是什么意思")).isInstanceOf(ApiException.class);
        long id=Long.parseLong(message.assistantMessageId());
        assertThatThrownBy(()->service.save(OWNER,id,true)).isInstanceOf(ApiException.class);
        answer("引文 [C1]",()->{});
        service.stream(OWNER,id,(k,v)->{});
        var citations=(List<?>)service.result(OWNER,id).get("citations");
        assertThat(((Map<?,?>)citations.get(0)).get("canRead")).isEqualTo(false);
        service.rate(OWNER,id,"HELPFUL",null);
        service.rate(OWNER,id,"INCORRECT","重新核对");
        service.save(OWNER,id,true);
        service.save(OWNER,id,true);
        assertThat(service.saved(OWNER)).hasSize(1);
        assertThat(service.result(OWNER,id)).containsEntry("rating","INCORRECT").containsEntry("saved",true);
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
        assertThat(service.result(OWNER,id)).containsEntry("invalidKeys",List.of("C1")).containsEntry("citations",List.of());
        assertThatThrownBy(()->sessions.submit(OWNER,session,UUID.randomUUID().toString(),"追问",REVISION)).isInstanceOf(ApiException.class);
        service.save(OWNER,id,false);
        assertThat(service.saved(OWNER)).isEmpty();
        sessions.archive(OWNER,session);
        assertThatThrownBy(()->service.rate(OWNER,id,"HELPFUL",null)).isInstanceOf(ApiException.class);
    }
    @Test void refusal(){
        long id=submit("无相关记录");
        service.stream(OWNER,id,(k,v)->{});
        assertThat(service.result(OWNER,id)).containsEntry("status","REFUSED");
        verifyNoInteractions(client);
    }
    @Test void revoked(){
        long id=submit("固定名称");
        answer("合成 [C1]",()->db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT));
        service.stream(OWNER,id,(k,v)->{});
        assertThat(service.result(OWNER,id)).containsEntry("errorCode","EVIDENCE_REVOKED").containsEntry("body","");
    }
    @Test void nextDeltaAfterRevocationIsSuppressed(){
        long id=submit("固定名称");
        when(client.generate(anyMap(),any(),any())).thenAnswer(i->{
            Consumer<String> emit=i.getArgument(1);
            emit.accept("第一段");
            db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
            emit.accept("不可发送");
            return null;
        });
        var events=new ArrayList<String>();
        service.stream(OWNER,id,(k,v)->events.add(k));
        assertThat(events).containsExactly("meta","delta","error");
        assertThat(service.result(OWNER,id)).containsEntry("errorCode","EVIDENCE_REVOKED");
    }
    @Test void upstreamTimeoutIsTerminal(){
        long id=submit("固定名称");
        when(client.generate(anyMap(),any(),any())).thenThrow(new GenerationClient.Failure("UPSTREAM_TIMEOUT"));
        service.stream(OWNER,id,(k,v)->{});
        assertThat(service.result(OWNER,id)).containsEntry("errorCode","UPSTREAM_TIMEOUT");
    }
    @Test void stopped(){
        long id=submit("固定名称");
        answer("合成 [C1]",()->service.stop(OWNER,id));
        service.stream(OWNER,id,(k,v)->{});
        assertThat(service.result(OWNER,id)).containsEntry("status","STOPPED").containsEntry("body","");
    }
    @Test void invalidCitation(){
        long id=submit("固定名称");
        answer("伪造 [C9]",()->{});
        service.stream(OWNER,id,(k,v)->{});
        assertThat(service.result(OWNER,id)).containsEntry("errorCode","INVALID_CITATION");
    }
    @Test void disconnectAndRecover(){
        long id=submit("固定名称");
        service.stream(OWNER,id,(k,v)->{throw new java.io.UncheckedIOException(new java.io.IOException());});
        assertThat(service.result(OWNER,id)).containsEntry("errorCode","DISCONNECTED");
        long next=submit("固定名称");
        db.update("UPDATE qa_runs SET created_at=UTC_TIMESTAMP()-INTERVAL 5 MINUTE WHERE assistant_message_id=?",next);
        service.recover();
        assertThat(service.result(OWNER,next)).containsEntry("errorCode","RUN_TIMEOUT");
    }
    @Test @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="TCM_Q3_REAL",matches="1")
    void real()throws Exception{
        long id=submit("固定名称对应的合成测试文本是什么？简短摘录并标注 [C1]");
        var mvc=org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(
            new cn.tcm.platform.qa.api.QaController(sessions,actual,json)).build();
        var stream=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
            .get("/api/v1/qa/messages/"+id+"/stream").principal(()->Long.toString(OWNER))).andReturn().getResponse();
        assertThat(stream.getContentAsString()).contains("event: delta","event: citation","event: done");
        var result=actual.result(OWNER,id);
        assertThat(result.get("status")).as("code=%s",result.get("errorCode")).isEqualTo("COMPLETED");
        assertThat((List<?>)result.get("citations")).hasSize(1);
    }
}
