package cn.tcm.platform.qa;

import cn.tcm.platform.qa.infrastructure.*;
import cn.tcm.platform.source.application.SourceJobs;
import cn.tcm.platform.common.ApiException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;

class IndexJobsAdminIntegrationTest extends IndexBusinessFixture {
    @Autowired SourceJobs admin;
    @Autowired IndexOutbox outbox;
    @Test void authorizedRetryAdvancesDispatchAndPreservesAttempts()throws Exception{
        generation();long id=outbox.enqueueBuild("VECTOR_INDEX",target,1,Instant.now());
        db.update("UPDATE async_jobs SET status='DEAD' WHERE id=?",id);
        assertThatThrownBy(()->admin.retry(OWNER,id)).isInstanceOf(ApiException.class);
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,rp.role_id FROM sys_role_permissions rp JOIN sys_permissions p ON p.id=rp.permission_id WHERE p.code='system:job:manage' LIMIT 1",OWNER);
        db.update("INSERT INTO async_jobs(job_type,idempotency_key,revision_id,status) VALUES('GRAPH_SYNC','legacy_no_payload',?,'DEAD')",REVISION);
        var rows=admin.list(OWNER,1,20,"DEAD","GRAPH_SYNC").items();
        assertThat(rows).anySatisfy(row->assertThat(row).containsEntry("transport","NO_DISPATCH").containsEntry("retryEligible",false));
        var result=admin.retry(OWNER,id);
        assertThat(result).containsEntry("status","QUEUED").containsKeys("transport","indexProgress").doesNotContainKeys("payload","runToken");
        assertThat(scalar("SELECT dispatch_version FROM rag_index_dispatches WHERE job_id=?",id)).isEqualTo(2);
        assertThatThrownBy(()->admin.retry(OWNER,id)).isInstanceOf(ApiException.class);
    }
}
