package cn.tcm.platform.messaging.infrastructure;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.mock.env.MockEnvironment;
import java.time.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MessageRelayTest {
    private final Clock clock=Clock.systemUTC();
    private final ObjectMapper json=new ObjectMapper().findAndRegisterModules();
    @SuppressWarnings("unchecked")
    private final ObjectProvider<MessageSockets> provider=mock(ObjectProvider.class);

    @Test void expiredAndReplayedLocalGrantsFail() throws Exception {
        var relay=new MessageRelay(new MockEnvironment(),provider,json,clock);
        var grant=new MessageSockets.Grant(1,"family",1,clock.instant().plusSeconds(10));
        String key=relay.store(grant);
        assertThat(relay.take(key)).isEqualTo(grant);
        assertThat(relay.take(key)).isNull();
        var stale=new MessageSockets.Grant(2,"old",1,Instant.EPOCH);
        String old=relay.store(stale);
        relay.store(grant);
        assertThat(relay.take(old)).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void unavailableRedisRejectsNewTicketsAndLeavesWorkRetryable(boolean stalled) throws Exception {
        // Either accept TCP without replying or reserve a port without listening.
        var loopback=java.net.InetAddress.getByName("127.0.0.1");
        try(var listener=stalled?new java.net.ServerSocket(0,4,loopback):null;
            var reserved=new java.net.Socket()) {
            if(!stalled) reserved.bind(new java.net.InetSocketAddress(loopback,0));
            int port=stalled?listener.getLocalPort():reserved.getLocalPort();
            var env=new MockEnvironment()
                    .withProperty("tcm.messaging.redis.namespace","test_unavailable")
                    .withProperty("tcm.messaging.redis.port",""+port)
                    .withProperty("tcm.messaging.redis.password",java.util.UUID.randomUUID().toString());
            var relay=new MessageRelay(env,provider,json,clock);
            try {
                var grant=new MessageSockets.Grant(1,"family",1,clock.instant().plusSeconds(30));
                assertThatThrownBy(()->relay.store(grant)).isInstanceOfSatisfying(
                        cn.tcm.platform.common.ApiException.class, e->assertThat(e.status).isEqualTo(503));
                var job=new MessageOutbox.Lease(1,"lease",new MessageRelay.Hint(1,"11","1","DM_NEW"));
                var tx=new org.springframework.transaction.support.TransactionTemplate(
                        mock(org.springframework.transaction.PlatformTransactionManager.class));
                var worker=spy(new MessageOutbox(tx,null,relay));
                doReturn(job,(MessageOutbox.Lease)null).when(worker).claim(null);
                doReturn(true).when(worker).finish(eq(job),anyBoolean());
                worker.deliver();
                verify(worker).finish(job,false);
                verify(worker,never()).finish(job,true);
            } finally { relay.stop(); }
        }
    }

    @Test @EnabledIfEnvironmentVariable(named="TCM_M3_REDIS",matches="1")
    void sharedSingleUseTicketAndCrossNodeHint() throws Exception {
        var env=new StandardEnvironment();
        assertThat(env.getProperty("tcm.messaging.redis.namespace")).startsWith("test_");
        var first=new MessageRelay(env,provider,json,clock);
        var second=new MessageRelay(env,provider,json,clock);
        try {
            var sockets=mock(MessageSockets.class);
            when(provider.getObject()).thenReturn(sockets);
            second.subscribe();
            var grant=new MessageSockets.Grant(1,"family",1,clock.instant().plusSeconds(30));
            String key=first.store(grant);
            assertThat(second.take(key)).isEqualTo(grant);
            assertThat(first.take(key)).isNull();
            var hint=new MessageRelay.Hint(1,"31","1","DM_NEW");
            first.publish(hint);
            verify(sockets,timeout(4000)).hint(hint);
        } finally { second.stop(); first.stop(); }
    }
}
