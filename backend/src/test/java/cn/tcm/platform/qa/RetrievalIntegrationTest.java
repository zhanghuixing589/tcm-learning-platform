package cn.tcm.platform.qa;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.content.ContentSupport;
import cn.tcm.platform.knowledge.application.RagEligibility;
import cn.tcm.platform.qa.domain.RagContracts.*;
import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.infrastructure.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RetrievalIntegrationTest extends IndexBusinessFixture {
    @Autowired RagEligibility eligibility;
    @Autowired IndexReadFence fence;
    @Autowired IndexRedisProperties props;
    RetrievalClient client;
    RetrievalService service;
    String vector,graph,hash;
    @BeforeEach void currentPair()throws Exception{
        generation();events.resourceChanged(RESOURCE,"publish");long epoch=scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target);
        long snapshot=targets.commit(target,epoch,manifests.prepare(REVISION));var c=new ContentSupport(db);var ids=new ArrayList<Long>();
        for(String channel:List.of("VECTOR","GRAPH")){
            String type=channel.equals("VECTOR")?"VECTOR_INDEX":"GRAPH_SYNC";
            long job=scalar("SELECT id FROM async_jobs WHERE revision_id=81003 AND job_type=? AND JSON_EXTRACT(payload,'$.contractVersion')=2",type);
            long attempt=c.insert("INSERT INTO async_job_attempts(job_id,attempt_no,run_token,started_at,status) VALUES(?,1,?,UTC_TIMESTAMP(3),'RUNNING')",job,UUID.randomUUID().toString());
            long artifact=c.insert("INSERT INTO rag_index_artifacts(generation_id,job_id,attempt_id,revision_id,channel,snapshot_id,content_hash,fact_hash,expected_count,storage_key,status) SELECT ?,?,?,81003,?,id,content_hash,fact_hash,0,?,'READY' FROM rag_index_snapshots WHERE id=?",generation,job,attempt,channel,"q1_"+UUID.randomUUID(),snapshot);ids.add(artifact);
            db.update("UPDATE async_jobs SET status='RUNNING',run_token=?,lease_until=UTC_TIMESTAMP(3)+INTERVAL 90 SECOND WHERE id=?",UUID.randomUUID().toString(),job);
        }
        ledger.pointArtifacts(target,epoch,snapshot,ids.get(0),ids.get(1));
        db.update("UPDATE rag_index_generations SET status='ACTIVE' WHERE id=?",generation);
        db.update("UPDATE rag_index_head SET active_generation_id=? WHERE id=1",generation);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",OWNER);
        client=mock(RetrievalClient.class);
        service=new RetrievalService(db,c,eligibility,fence,client,props);
        hash=eligibility.require(REVISION).get(0).quoteHash();
        vector=ids.get(0).toString();graph=ids.get(1).toString();
    }
    private RetrievalHit hit(String id,String text,double distance){
        return new RetrievalHit(id,"81003","81009",null,"VECTOR","cosine_distance",distance,hash,text);
    }
    @Test void scoreByDistanceThenFuseEvidenceWithoutCountingReplays(){
        when(client.fetch(any(),anyList())).thenAnswer(i->{
            Retrieval q=i.getArgument(0);
            var hits=q.channels().contains("VECTOR")?List.of(hit(vector,"合成测试",0.9),hit(vector,"合成测试",0.1)):
                List.of(new RetrievalHit(graph,"81003","81009",null,"GRAPH","NAME_LOOKUP",null,hash,"固定名称"));
            return new RetrievalResult(1,q.generation(),q.configHash(),hits);
        });
        var r=service.retrieve(OWNER,"固定别名",5);
        assertThat(r.candidates()).hasSize(1);
        assertThat(r.candidates().get(0).signals()).hasSize(3);
        assertThat(r.candidates().get(0).signals().get(1).rawMetric()).isEqualTo(0.1);
        assertThat(r.candidates().get(0).score()).isCloseTo(3.0/61,within(1e-10));
    }
    @Test void remoteCannotForgeStructuredOrReplaceQuoteOrCrossChannels(){
        when(client.fetch(any(),anyList())).thenAnswer(i->{
            Retrieval q=i.getArgument(0);
            return new RetrievalResult(1,q.generation(),q.configHash(),List.of(
                hit(vector,"伪造",0.1),hit(graph,"合成测试",0.1),hit("999999","合成测试",0.1),
                new RetrievalHit(null,"81003","81009",null,"STRUCTURED","alias",null,hash,"合成测试")));
        });
        assertThat(service.retrieve(OWNER,"无关文本",5).candidates()).isEmpty();
    }
    @Test void untrustedGenerationAndTimeoutLeaveOnlyLocalEvidence(){
        when(client.fetch(any(),anyList())).thenReturn(new RetrievalResult(1,"foreign","a".repeat(64),List.of()))
            .thenThrow(new IllegalStateException());
        var r=service.retrieve(OWNER,"固定名称",5);
        assertThat(r.unavailable()).containsExactly("VECTOR","GRAPH");
        assertThat(r.candidates().get(0).signals()).hasSize(1);
    }
    @Test void revocationWhileRemoteInFlightDiscardsEvenPriorStructuredMatch(){
        when(client.fetch(any(),anyList())).thenAnswer(i->{
            Retrieval q=i.getArgument(0);
            db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
            return new RetrievalResult(1,q.generation(),q.configHash(),List.of(hit(vector,"合成测试",0.1)));
        });
        assertThat(service.retrieve(OWNER,"固定名称",5).candidates()).isEmpty();
    }
    @Test void changingHeadIsAConflict(){
        when(client.fetch(any(),anyList())).thenAnswer(i->{
            db.update("UPDATE rag_index_head SET lock_version=lock_version+1 WHERE id=1");
            throw new IllegalStateException();
        });
        assertThatThrownBy(()->service.retrieve(OWNER,"固定名称",5)).isInstanceOf(ApiException.class);
    }
}
