package cn.tcm.platform.qa;

import cn.tcm.platform.qa.application.*;
import cn.tcm.platform.qa.infrastructure.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;

class IndexJobLeaseIntegrationTest extends IndexBusinessFixture {
    @Autowired IndexLeaseValidation validation;
    @Autowired IndexJobs jobs;@Autowired IndexOutbox outbox;@Autowired IndexDispatchRepository dispatch;
    long job;String hash;JsonNode message;
    @BeforeEach void prepareExecution()throws Exception {
        generation();targets.commit(target,1,manifests.prepare(REVISION));
        hash=db.queryForObject("SELECT config_hash FROM rag_index_generations WHERE id=?",String.class,generation);
        job=outbox.enqueueBuild("VECTOR_INDEX",target,1,Instant.now().minusSeconds(1));
        var p=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(db.queryForObject("SELECT payload FROM async_jobs WHERE id=?",String.class,job));p.remove(java.util.List.of("contractVersion","configHash"));
        var slot=db.queryForMap("SELECT * FROM rag_index_dispatches WHERE job_id=?",job);
        message=p.put("schemaVersion",1).put("jobId",Long.toString(job)).put("dispatchId",slot.get("id").toString()).put("dispatchVersion",((Number)slot.get("dispatch_version")).longValue());
    }
    IndexJobs.Lease claim(){return jobs.claim(message,"1-0","lease_test",hash).lease();}
    @Test void directedClaimDuplicatesDoNotConsumeAttemptsAndHardDeadlineStopsHeartbeat(){
        ((com.fasterxml.jackson.databind.node.ObjectNode)message).put("targetEpoch",1L);
        var lease=claim();assertThat(lease).isNotNull();assertThat(lease.artifactId()).isPositive();
        assertThat(claim()).isNull();assertThat(scalar("SELECT attempt_count FROM async_jobs WHERE id=?",job)).isEqualTo(1);
        assertThat(jobs.live(job,lease.runToken())).isTrue();assertThat(jobs.heartbeat(lease)).isTrue();
        var foreign=new IndexJobs(db,json,manager,new IndexRedisProperties(false,false,"foreign",null,null),manifests,targets);
        assertThat(foreign.live(job,lease.runToken())).isFalse();assertThat(foreign.heartbeat(lease)).isFalse();
        assertThat(jobs.live(job,lease.runToken().toUpperCase())).isFalse();
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_batches WHERE artifact_id=?",lease.artifactId())).isEqualTo(1);
        db.update("UPDATE async_job_attempts SET started_at=UTC_TIMESTAMP(3)-INTERVAL 901 SECOND WHERE id=?",lease.attemptId());
        assertThat(jobs.live(job,lease.runToken())).isFalse();assertThat(jobs.heartbeat(lease)).isFalse();assertThat(jobs.recover()).isEqualTo(1);
        assertThat(db.queryForObject("SELECT status FROM async_job_attempts WHERE id=?",String.class,lease.attemptId())).isEqualTo("EXPIRED");
    }
    @Test void persistentRetryRevokesTokenAdvancesDispatchAndIsolatesNextArtifact()throws Exception {
        var old=claim();assertThat(jobs.retry(old)).isTrue();assertThat(jobs.retry(old)).isFalse();
        assertThat(jobs.live(job,old.runToken())).isFalse();assertThat(jobs.heartbeat(old)).isFalse();
        assertThat(jobs.acknowledge(job,old.dispatchVersion())).isTrue();assertThat(jobs.claim(message,"1-0","other",hash).acknowledge()).isTrue();
        assertThat(db.queryForObject("SELECT status FROM rag_index_artifacts WHERE id=?",String.class,old.artifactId())).isEqualTo("DELETE_PENDING");
        db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",job);
        db.update("UPDATE rag_index_dispatches SET next_publish_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE job_id=?",job);
        ((com.fasterxml.jackson.databind.node.ObjectNode)message).put("dispatchVersion",scalar("SELECT dispatch_version FROM rag_index_dispatches WHERE job_id=?",job));var next=claim();
        assertThat(next.attemptNo()).isEqualTo(2);assertThat(next.artifactId()).isNotEqualTo(old.artifactId());assertThat(next.runToken()).isNotEqualTo(old.runToken());
        assertThat(jobs.heartbeat(old)).isFalse();assertThat(jobs.acknowledge(job,next.dispatchVersion())).isFalse();
    }
    @Test void expiryOnlyRecoveredAfterDeadlineAndExhaustionIsDurable(){
        var lease=claim();assertThat(jobs.recover()).isZero();
        db.update("UPDATE async_jobs SET lease_until=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND,max_attempts=1 WHERE id=?",job);
        assertThat(jobs.recover()).isEqualTo(1);assertThat(jobs.recover()).isZero();
        assertThat(db.queryForObject("SELECT status FROM async_jobs WHERE id=?",String.class,job)).isEqualTo("DEAD");
        assertThat(jobs.acknowledge(job,lease.dispatchVersion())).isTrue();assertThat(claim()).isNull();
    }
    @Test void futureDueWrongConfigAndForeignContextCannotClaim(){
        assertThat(jobs.claim(message,"1-0","other","0".repeat(64)).lease()).isNull();
        db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3)+INTERVAL 1 DAY WHERE id=?",job);assertThat(claim()).isNull();
        db.update("UPDATE async_jobs SET available_at=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id=?",job);
        db.update("UPDATE rag_index_targets SET target_epoch=2 WHERE id=?",target);assertThat(claim()).isNull();
        assertThat(db.queryForObject("SELECT status FROM async_jobs WHERE id=?",String.class,job)).isEqualTo("CANCELLED");
        assertThat(scalar("SELECT attempt_count FROM async_jobs WHERE id=?",job)).isZero();
    }
    @Test void forgedNotificationCannotUpgradeLegacyPayloadOrReopenHandledSlot(){
        db.update("UPDATE async_jobs SET payload=JSON_SET(payload,'$.contractVersion',1) WHERE id=?",job);assertThat(claim()).isNull();
        db.update("UPDATE async_jobs SET payload=JSON_SET(payload,'$.contractVersion',2) WHERE id=?",job);
        db.update("UPDATE rag_index_dispatches SET state='HANDLED',publish_owner=NULL,lease_until=NULL WHERE job_id=?",job);assertThat(claim()).isNull();
        assertThat(scalar("SELECT attempt_count FROM async_jobs WHERE id=?",job)).isZero();
    }
    @Test void removalReusesFrozenSetWithoutCreatingAnotherArtifact()throws Exception {
        var build=claim();assertThat(jobs.retry(build)).isTrue();
        long remove=outbox.enqueueRemoval(generation,"frozen_remove",0,Instant.now().minusSeconds(1));ledger.freezeCleanup(remove,java.util.List.of(build.artifactId()));
        var p=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(db.queryForObject("SELECT payload FROM async_jobs WHERE id=?",String.class,remove));p.remove(java.util.List.of("contractVersion","configHash"));var slot=db.queryForMap("SELECT * FROM rag_index_dispatches WHERE job_id=?",remove);
        p.put("schemaVersion",1).put("jobId",Long.toString(remove)).put("dispatchId",slot.get("id").toString()).put("dispatchVersion",((Number)slot.get("dispatch_version")).longValue());
        var lease=jobs.claim(p,"2-0","remove_test",hash).lease();assertThat(lease).isNotNull();assertThat(lease.artifactId()).isNull();
        var input=json.createObjectNode().put("operation","remove").put("contractVersion",2).put("jobId",Long.toString(remove)).put("attemptNo",1).put("generation",db.queryForObject("SELECT generation FROM rag_index_generations WHERE id=?",String.class,generation)).put("configHash",hash);
        input.putArray("artifactIds").add(build.artifactId().toString());
        assertThat(validation.validate(remove,lease.runToken(),input).path("items").size()).isEqualTo(1);
        input.withArray("artifactIds").add("999999");assertThatThrownBy(()->validation.validate(remove,lease.runToken(),input)).isInstanceOf(cn.tcm.platform.common.ApiException.class);
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_artifacts WHERE job_id=?",remove)).isZero();
    }
}
