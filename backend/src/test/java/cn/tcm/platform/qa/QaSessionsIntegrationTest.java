package cn.tcm.platform.qa;

import cn.tcm.platform.qa.application.QaSessions;
import cn.tcm.platform.common.ApiException;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class QaSessionsIntegrationTest extends IndexBusinessFixture {
    @Autowired QaSessions sessions;
    @BeforeEach void grant(){db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT ?,id FROM sys_roles WHERE code='LEARNER'",OWNER);}
    @Test void sameKeyReturnsSamePairAndDifferentBodyConflicts(){
        long id=Long.parseLong(sessions.create(OWNER,"合成测试"));String key=UUID.randomUUID().toString();
        var first=sessions.submit(OWNER,id,key,"问题😀");
        assertThat(sessions.submit(OWNER,id,key,"问题😀")).isEqualTo(first);
        assertThatThrownBy(()->sessions.submit(OWNER,id,key,"不同问题")).isInstanceOf(ApiException.class);
        assertThat(sessions.history(OWNER,id)).hasSize(2);
    }
    @Test void activeSessionCannotBeArchivedOrAcceptAnotherRun(){
        long id=Long.parseLong(sessions.create(OWNER,"合成测试"));
        sessions.submit(OWNER,id,UUID.randomUUID().toString(),"问题");
        assertThatThrownBy(()->sessions.submit(OWNER,id,UUID.randomUUID().toString(),"问题二")).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->sessions.archive(OWNER,id)).isInstanceOf(ApiException.class);
    }
    @Test void archiveHidesHistoryAndSubmit(){
        long id=Long.parseLong(sessions.create(OWNER,"合成测试"));sessions.archive(OWNER,id);
        assertThat(sessions.list(OWNER)).isEmpty();
        assertThatThrownBy(()->sessions.history(OWNER,id)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->sessions.submit(OWNER,id,UUID.randomUUID().toString(),"问题")).isInstanceOf(ApiException.class);
    }
    @Test void ownerAndActiveAccountAreRequired(){
        long id=Long.parseLong(sessions.create(OWNER,"合成测试"));
        db.update("INSERT INTO sys_users(id,username,password_hash,nickname) VALUES(81999,'q3_other','unused','other')");
        db.update("INSERT INTO sys_user_roles(user_id,role_id) SELECT 81999,id FROM sys_roles WHERE code='LEARNER'");
        assertThatThrownBy(()->sessions.history(81999,id)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->sessions.submit(81999,id,UUID.randomUUID().toString(),"越权问题")).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->sessions.archive(81999,id)).isInstanceOf(ApiException.class);
        db.update("UPDATE sys_users SET status='DISABLED' WHERE id=?",OWNER);
        assertThatThrownBy(()->sessions.history(OWNER,id)).isInstanceOf(ApiException.class);
    }
}
