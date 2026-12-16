package cn.tcm.platform.qa;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

class IndexPublicationIntegrationTest extends IndexBusinessFixture {
    @Test void noGenerationKeepsDurableIntentEvenWhenCoarseIndexabilityFails(){
        db.update("UPDATE source_documents SET rag_use_allowed=0 WHERE id=81004");long catalog=scalar("SELECT catalog_version FROM rag_index_head WHERE id=1");
        events.resourceChanged(RESOURCE,"publication:fixture");events.resourceChanged(RESOURCE,"publication:fixture");
        assertThat(scalar("SELECT COUNT(*) FROM async_jobs WHERE revision_id=81003 AND last_error='WAITING_FOR_GENERATION'")).isEqualTo(1);
        assertThat(scalar("SELECT COUNT(*) FROM rag_index_dispatches")).isZero();assertThat(scalar("SELECT catalog_version FROM rag_index_head WHERE id=1")).isEqualTo(catalog+1);
    }
    @Test void activeAndBuildingTargetsBothReceiveTwoCanonicalJobsAndEventReplayIsIdempotent()throws Exception {
        generation();db.update("UPDATE rag_index_generations SET status='ACTIVE' WHERE id=?",generation);long first=generation;
        generation();events.resourceChanged(RESOURCE,"approved");
        assertThat(scalar("SELECT COUNT(*) FROM async_jobs WHERE revision_id=81003 AND JSON_EXTRACT(payload,'$.contractVersion')=2")).isEqualTo(4);
        events.resourceChanged(RESOURCE,"approved");assertThat(scalar("SELECT COUNT(*) FROM rag_index_dispatches")).isEqualTo(4);
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE generation_id=? AND resource_id=81002",first)).isEqualTo(2);
    }
    @Test void businessRollbackAlsoRollsBackTargetsJobsDispatchAndCatalog()throws Exception {
        generation();long catalog=scalar("SELECT catalog_version FROM rag_index_head WHERE id=1");
        var nested=new TransactionTemplate(manager);nested.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        assertThatThrownBy(()->nested.executeWithoutResult(s->{db.update("UPDATE content_resources SET visibility_status='SUSPENDED' WHERE id=81002");events.resourceChanged(RESOURCE,"rollback");throw new IllegalStateException("fixture rollback");})).hasMessage("fixture rollback");
        assertThat(db.queryForObject("SELECT visibility_status FROM content_resources WHERE id=81002",String.class)).isEqualTo("PUBLISHED");
        assertThat(scalar("SELECT target_epoch FROM rag_index_targets WHERE id=?",target)).isEqualTo(1);assertThat(scalar("SELECT COUNT(*) FROM async_jobs WHERE revision_id=81003")).isZero();assertThat(scalar("SELECT catalog_version FROM rag_index_head WHERE id=1")).isEqualTo(catalog);
    }
    @Test void queuedWaitingIntentCanBeNormalizedWhenAGenerationBecomesAvailable()throws Exception {
        events.resourceChanged(RESOURCE,"before-generation");long intent=scalar("SELECT id FROM async_jobs WHERE revision_id=81003");generation();
        assertThat(events.resumeWaiting(intent)).hasSize(2);assertThat(events.resumeWaiting(intent)).isEmpty();
        assertThat(db.queryForObject("SELECT last_error FROM async_jobs WHERE id=?",String.class,intent)).isEqualTo("INTENT_REPLACED");
    }
}
