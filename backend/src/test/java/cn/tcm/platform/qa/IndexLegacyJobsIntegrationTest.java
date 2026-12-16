package cn.tcm.platform.qa;

import cn.tcm.platform.content.ContentSupport;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class IndexLegacyJobsIntegrationTest extends IndexBusinessFixture {
    long job(String type,String payload,String status){return new ContentSupport(db).insert("INSERT INTO async_jobs(job_type,idempotency_key,revision_id,payload,status,available_at) VALUES(?,?,81003,?,?,'2000-01-02 03:04:05.123')",type,"legacy_"+UUID.randomUUID(),payload,status);}
    @Test void validPairBecomesOneCanonicalPairAndKeepsHistoryScheduleAndBody()throws Exception {
        generation();long vector=job("VECTOR_INDEX",null,"QUEUED"),graph=job("GRAPH_SYNC","{\"contractVersion\":1,\"reason\":\"fixture\"}","RETRY_WAIT");
        var due=db.queryForObject("SELECT available_at FROM async_jobs WHERE id=?",java.sql.Timestamp.class,vector);
        assertThat(legacy.normalizeOne(vector)).isTrue();assertThat(legacy.normalizeOne(graph)).isTrue();assertThat(legacy.normalizeOne(vector)).isFalse();
        assertThat(scalar("SELECT COUNT(*) FROM async_jobs WHERE revision_id=81003 AND JSON_EXTRACT(payload,'$.contractVersion')=2 AND status='QUEUED'")).isEqualTo(2);
        assertThat(db.queryForObject("SELECT available_at FROM async_jobs WHERE id=?",java.sql.Timestamp.class,vector)).isEqualTo(due);
        var vp=json.readTree(db.queryForObject("SELECT payload FROM async_jobs WHERE id=?",String.class,vector));var gp=json.readTree(db.queryForObject("SELECT payload FROM async_jobs WHERE id=?",String.class,graph));assertThat(vp.path("replacementJobIds")).isEqualTo(gp.path("replacementJobIds"));assertThat(gp.path("reason").asText()).isEqualTo("fixture");
        assertThat(db.queryForObject("SELECT body FROM content_revisions WHERE id=81003",String.class)).isEqualTo("synthetic");
    }
    @Test void activeLeaseAndSucceededHistoryAreUntouchedButExpiredAttemptIsArchived()throws Exception {
        generation();long running=job("VECTOR_INDEX",null,"RUNNING"),succeeded=job("GRAPH_SYNC",null,"SUCCEEDED");String token=UUID.randomUUID().toString();
        db.update("UPDATE async_jobs SET lease_until=UTC_TIMESTAMP(3)+INTERVAL 90 SECOND,run_token=? WHERE id=?",token,running);
        db.update("INSERT INTO async_job_attempts(job_id,attempt_no,run_token,started_at,status) VALUES(?,1,?,UTC_TIMESTAMP(3),'RUNNING')",running,token);
        assertThat(legacy.normalizeOne(running)).isFalse();assertThat(legacy.normalizeOne(succeeded)).isFalse();
        assertThat(db.queryForObject("SELECT run_token FROM async_jobs WHERE id=?",String.class,running)).isEqualTo(token);
        db.update("UPDATE async_jobs SET lease_until=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",running);assertThat(legacy.normalizeOne(running)).isTrue();
        assertThat(db.queryForObject("SELECT status FROM async_job_attempts WHERE job_id=?",String.class,running)).isEqualTo("EXPIRED");
        assertThat(db.queryForObject("SELECT status FROM async_jobs WHERE id=?",String.class,succeeded)).isEqualTo("SUCCEEDED");
    }
    @Test void noGenerationWaitsWithoutAttemptAndRevokedOldIntentCancels()throws Exception {
        long id=job("VECTOR_INDEX",null,"QUEUED");assertThat(legacy.normalizeOne(id)).isFalse();assertThat(db.queryForObject("SELECT last_error FROM async_jobs WHERE id=?",String.class,id)).isEqualTo("WAITING_FOR_GENERATION");
        assertThat(scalar("SELECT COUNT(*) FROM async_job_attempts WHERE job_id=?",id)).isZero();
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=81004");assertThat(legacy.normalizeOne(id)).isTrue();assertThat(db.queryForObject("SELECT last_error FROM async_jobs WHERE id=?",String.class,id)).isEqualTo("LEGACY_INELIGIBLE");
        assertThat(db.queryForObject("SELECT visibility_status FROM content_resources WHERE id=81002",String.class)).isEqualTo("PUBLISHED");
    }
    @Test void foreignNamespaceAndMalformedVersionsAreNotRewritten(){
        long foreign=job("VECTOR_INDEX","{\"namespace\":\"foreign\"}","QUEUED"),bad=job("GRAPH_SYNC","{\"contractVersion\":true}","QUEUED");
        assertThat(legacy.normalizeOne(foreign)).isFalse();assertThat(legacy.normalizeOne(bad)).isFalse();assertThat(scalar("SELECT COUNT(*) FROM async_jobs WHERE status='CANCELLED' AND id IN (?,?)",foreign,bad)).isZero();
    }
    @Test void futureScheduledIntentIsNeitherNormalizedNorPulledForward()throws Exception {
        generation();long id=job("VECTOR_INDEX",null,"QUEUED");db.update("UPDATE async_jobs SET available_at='2030-01-02 03:04:05.123' WHERE id=?",id);
        assertThat(legacy.normalizeOne(id)).isFalse();assertThat(scalar("SELECT COUNT(*) FROM rag_index_dispatches")).isZero();
    }
}
