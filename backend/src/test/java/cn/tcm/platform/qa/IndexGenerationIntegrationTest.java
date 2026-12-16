package cn.tcm.platform.qa;

import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.domain.IndexManifest;
import cn.tcm.platform.qa.infrastructure.*;
import cn.tcm.platform.common.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class IndexGenerationIntegrationTest extends IndexBusinessFixture {
    @Autowired IndexOutbox outbox;
    @Autowired IndexReadFence fence;
    @Autowired IndexSummaryCache cache;
    @Autowired IndexRedisProperties props;
    IndexGenerationService service;
    IndexClient client;
    JsonNode cfg;
    @BeforeEach void prepareGeneration()throws Exception{
        generation();
        cfg=json.readTree(db.queryForObject("SELECT config FROM rag_index_generations WHERE id=?",String.class,generation));
        client=mock(IndexClient.class);when(client.config()).thenReturn(cfg);
        service=new IndexGenerationService(db,manager,json,client,ledger,outbox,fence,mock(IndexWork.class),cache,props);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,rp.role_id FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code='system:job:manage' LIMIT 1",OWNER);
    }
    ObjectNode request(){return json.createObjectNode().put("requestKey",UUID.randomUUID().toString()).put("expectedHeadVersion",0).put("reason","test");}
    @Test void independentReviewPublishesBothIntents(){
        publishWithIndependentReviewer();
        assertThat(scalar("SELECT COUNT(DISTINCT j.job_type) FROM async_jobs j JOIN rag_index_dispatches d ON d.job_id=j.id WHERE j.revision_id=? AND j.job_type IN ('VECTOR_INDEX','GRAPH_SYNC')",REVISION)).isEqualTo(2);
    }
    @Test void rejectsUnauthorizedAndChecksIdempotency(){
        assertThatThrownBy(()->service.detail(999999,generation)).isInstanceOf(ApiException.class);
        var body=request().put("generation","another");
        var created=service.change(OWNER,"CREATE",0,body);
        assertThat(service.change(OWNER,"CREATE",0,body).toString()).contains(created.path("id").asText());
        service.seed(created.path("id").asLong());
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_targets WHERE generation_id=?",created.path("id").asLong())).isPositive();
        assertThatThrownBy(()->service.change(OWNER,"CREATE",0,body.put("generation","changed"))).isInstanceOf(ApiException.class);
    }
    @Test void incompleteCheckCannotActivate(){
        service.change(OWNER,"CHECK",generation,request());service.check(generation);
        assertThat(db.queryForObject("SELECT check_state FROM rag_index_generations WHERE id=?",String.class,generation)).isEqualTo("FAILED");
    }
    @Test void staleCatalogCannotActivate(){
        String check=UUID.randomUUID().toString();
        db.update("UPDATE rag_index_generations SET status='READY',check_id=?,check_state='PASSED',check_build_epoch=build_epoch,check_catalog_version=0,member_count=1,check_manifest_hash=REPEAT('b',64),checked_at=UTC_TIMESTAMP(3) WHERE id=?",check,generation);
        db.update("UPDATE rag_index_head SET catalog_version=catalog_version+1");
        var input=request().put("expectedManifestHash","b".repeat(64)).put("checkId",check);
        assertThatThrownBy(()->service.change(OWNER,"ACTIVATE",generation,input)).isInstanceOf(ApiException.class);
    }

    @Test void zeroEligibleMembersNeverPass(){
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=?",DOCUMENT);
        db.update("UPDATE rag_index_targets SET state='EXCLUDED',last_error='RIGHTS_NOT_GRANTED' WHERE id=?",target);
        service.change(OWNER,"CHECK",generation,request());
        service.check(generation);
        assertThat(db.queryForObject("SELECT check_state FROM rag_index_generations WHERE id=?",String.class,generation)).isEqualTo("FAILED");
    }
    @Test void expiredOrChangedBuildCannotActivate(){
        String check=UUID.randomUUID().toString();
        var body=request().put("expectedManifestHash","a".repeat(64)).put("checkId",check);
        db.update("UPDATE rag_index_generations SET status='READY',check_state='PASSED',check_id=?,check_manifest_hash=REPEAT('a',64),check_build_epoch=build_epoch,check_catalog_version=(SELECT catalog_version FROM rag_index_head WHERE id=1),checked_at=UTC_TIMESTAMP(3)-INTERVAL 61 SECOND,member_count=1 WHERE id=?",check,generation);
        assertThatThrownBy(()->service.change(OWNER,"ACTIVATE",generation,body)).isInstanceOf(ApiException.class);
        db.update("UPDATE rag_index_generations SET checked_at=UTC_TIMESTAMP(3),build_epoch=build_epoch+1 WHERE id=?",generation);
        assertThatThrownBy(()->service.change(OWNER,"ACTIVATE",generation,body)).isInstanceOf(ApiException.class);
    }
    @Test void incompatibleConfigAndInvalidatedRetiredTargetsCannotRollback(){
        db.update("UPDATE rag_index_generations SET status='RETIRED' WHERE id=?",generation);
        db.update("UPDATE rag_index_targets SET state='EXCLUDED',last_error='GENERATION_RETIRED' WHERE id=?",target);
        ObjectNode other=cfg.deepCopy();other.put("embeddingModel","different");
        when(client.config()).thenReturn(other);
        assertThatThrownBy(()->service.change(OWNER,"CHECK",generation,request())).isInstanceOf(ApiException.class);
        when(client.config()).thenReturn(cfg);
        service.change(OWNER,"CHECK",generation,request());service.check(generation);
        assertThat(db.queryForObject("SELECT check_state FROM rag_index_generations WHERE id=?",String.class,generation)).isEqualTo("FAILED");
    }
}
