package cn.tcm.platform.qa;

import cn.tcm.platform.content.ContentSupport;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class IndexInvalidationIntegrationTest extends IndexBusinessFixture {
    @org.springframework.beans.factory.annotation.Autowired cn.tcm.platform.source.application.SourceRights rights;
    @org.springframework.beans.factory.annotation.Autowired cn.tcm.platform.identity.application.IdentityService identity;
    @Test void invalidationRevokesPointersJobsAndFreezesOnlyOldArtifactsThenRecoveryUsesNewEpoch()throws Exception {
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
        db.update("UPDATE sys_users SET status='DISABLED',credential_version=credential_version+1 WHERE id=81001");events.ownerChanged(OWNER,"disabled-1");events.ownerChanged(OWNER,"disabled-1");
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(epoch+1);
        assertThat(db.queryForMap("SELECT vector_artifact_id,graph_artifact_id,desired_snapshot_id FROM rag_index_targets WHERE id=?",target).values()).containsOnlyNulls();
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_cleanup_items WHERE artifact_id IN (?,?)",ids.get(0),ids.get(1))).isEqualTo(2);
        assertThat(scalar("SELECT COUNT(*) FROM async_job_attempts WHERE status='EXPIRED'")).isEqualTo(2);
        db.update("UPDATE sys_users SET status='ACTIVE',credential_version=credential_version+1 WHERE id=81001");events.ownerChanged(OWNER,"enabled-2");
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(epoch+2);
        long next=targets.commit(target,epoch+2,manifests.prepare(REVISION));assertThat(next).isNotEqualTo(snapshot);
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_cleanup_items WHERE artifact_id IN (?,?)",ids.get(0),ids.get(1))).isEqualTo(2);
    }
    @Test void reverseEndpointInvalidationRebuildsValidSourceAndRecoveryRetainsExcludedDependencies()throws Exception {
        relation("RELATED_TO");generation();targets.commit(target,1,manifests.prepare(REVISION));
        db.update("UPDATE content_resources SET visibility_status='SUSPENDED',lock_version=lock_version+1 WHERE id=81012");events.resourceChanged(81012,"target-disabled");
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(2);
        var excluded=manifests.prepare(REVISION);assertThat(excluded.manifest().path("facts").isEmpty()).isTrue();targets.commit(target,2,excluded);
        db.update("UPDATE content_resources SET visibility_status='PUBLISHED',lock_version=lock_version+1 WHERE id=81012");events.resourceChanged(81012,"target-enabled");
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(3);assertThat(manifests.prepare(REVISION).manifest().path("facts").size()).isEqualTo(1);
        assertThat(db.queryForObject("SELECT visibility_status FROM content_resources WHERE id=81002",String.class)).isEqualTo("PUBLISHED");
    }
    @Test void publicReadingAndDownloadRevocationAloneDoesNotChangeRagEligibility()throws Exception {
        generation();var c=manifests.prepare(REVISION);db.update("UPDATE source_documents SET public_reading_allowed=0,public_download_allowed=0 WHERE id=81004");
        assertThat(targets.commit(target,1,c)).isPositive();assertThat(manifests.prepare(REVISION).manifest().path("chunks").size()).isEqualTo(1);
        db.update("UPDATE source_documents SET rag_use_allowed=0,lock_version=lock_version+1 WHERE id=81004");events.documentChanged(DOCUMENT,"rag-revoked");assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(2);
        assertThatThrownBy(()->manifests.prepare(REVISION)).hasMessage("RIGHTS_NOT_GRANTED");
    }
    @Test void realRightsRestrictionOnlyInvalidatesOnRagOrQuoteChange()throws Exception {
        generation();db.update("UPDATE source_documents SET public_reading_allowed=1,public_download_allowed=1 WHERE id=81004");
        rights.restrict(OWNER,DOCUMENT,new cn.tcm.platform.source.application.SourceRights.Restriction(0,false,false,true,true,"fixture"));
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(1);
        rights.restrict(OWNER,DOCUMENT,new cn.tcm.platform.source.application.SourceRights.Restriction(1,false,false,true,false,"fixture"));
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(2);
        rights.restrict(OWNER,DOCUMENT,new cn.tcm.platform.source.application.SourceRights.Restriction(2,false,false,true,false,"fixture"));
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(2);
    }
    @Test void realAccountDisableEnableAndSecondDisableUseDistinctVersions()throws Exception {
        generation();db.update("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(81031,'q1_admin','unused','fixture')");
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT 81031,id FROM sys_roles WHERE code='ADMIN'");
        identity.status(81031,OWNER,new cn.tcm.platform.identity.api.IdentityDtos.Status("DISABLED"));
        identity.status(81031,OWNER,new cn.tcm.platform.identity.api.IdentityDtos.Status("DISABLED"));
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(2);
        identity.status(81031,OWNER,new cn.tcm.platform.identity.api.IdentityDtos.Status("ACTIVE"));
        identity.status(81031,OWNER,new cn.tcm.platform.identity.api.IdentityDtos.Status("DISABLED"));
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(4);
    }
}
