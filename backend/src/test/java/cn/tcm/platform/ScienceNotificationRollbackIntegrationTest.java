package cn.tcm.platform;

import cn.tcm.platform.science.infrastructure.ScienceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ScienceNotificationRollbackIntegrationTest extends ScienceWorkflowFixtures {
    @SpyBean ScienceRepository repository;
    @org.springframework.beans.factory.annotation.Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @Test @Transactional(propagation=Propagation.NOT_SUPPORTED)
    void publicationAndAuditRollBackWhenResultNotificationCannotBeSaved()throws Exception{
        var owner=user("CONTRIBUTOR");var operator=user("CONTENT_OPERATOR");var r=new org.springframework.transaction.support.TransactionTemplate(transactions).execute(status->{try{return approvedLow(owner,operator);}catch(Exception e){throw new IllegalStateException(e);}});
        doThrow(new IllegalStateException("Synthetic notification failure")).when(repository).notify(anyLong(),anyLong(),anyString(),eq("SCIENCE_PUBLISHED"),anyString(),anyString());
        try{publish(operator,r,500);}finally{reset(repository);}
        assertThat(current(owner,r).path("publicationState").asText()).isEqualTo("DRAFT");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM science_publication_events WHERE resource_id=?",Long.class,r.path("id").asLong())).isZero();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM sys_audit_logs WHERE action='SCIENCE_PUBLISH' AND object_key=?",Long.class,r.path("id").asText())).isZero();
    }
}
