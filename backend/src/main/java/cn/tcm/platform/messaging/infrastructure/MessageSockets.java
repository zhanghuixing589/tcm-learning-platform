package cn.tcm.platform.messaging.infrastructure;

import cn.tcm.platform.common.ApiException;
import cn.tcm.platform.identity.infrastructure.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.ServletContext;
import jakarta.websocket.*;
import jakarta.websocket.server.*;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name="tcm.messaging.enabled",havingValue="true")
public class MessageSockets implements SmartInitializingSingleton {
    public record Grant(long user,String family,int version,Instant expires) {}
    private record Client(Grant grant,Session session) {}
    public int connectionCount(){return clients.size();}
    private final Map<Session,Client> clients=new ConcurrentHashMap<>();
    private final IdentityMapper identity;
    private final SecurityProperties security;
    private final Clock clock;
    private final ServletContext servlet;
    private final MessageRelay relay;
    private final ObjectMapper json;

    public MessageSockets(IdentityMapper identity,SecurityProperties security,Clock clock,ServletContext servlet,
                          MessageRelay relay,ObjectMapper json) {
        this.identity=identity; this.security=security; this.clock=clock; this.servlet=servlet;
        this.relay=relay; this.json=json;
    }

    public Map<String,String> issue(long user,String family,int version) {
        var grant=new Grant(user,family,version,clock.instant().plusSeconds(30));
        return Map.of("ticket",relay.store(grant),"expiresAt",grant.expires().toString());
    }

    private boolean valid(Grant g) {
        var u=identity.selectById(g.user());
        return u!=null && "ACTIVE".equals(u.status) && u.credentialVersion==g.version()
                && identity.activeFamily(g.user(),g.family())>0;
    }

    @Override public void afterSingletonsInstantiated() {
        var server=(ServerContainer)servlet.getAttribute(ServerContainer.class.getName());
        if(server==null) return; // Mock servlet context
        try {
            var config=ServerEndpointConfig.Builder.create(Channel.class,"/ws/messages")
                .configurator(new ServerEndpointConfig.Configurator() {
                    @Override public boolean checkOrigin(String origin) {
                        return origin!=null && security.allowedOrigins().contains(origin);
                    }
                    @Override public <T> T getEndpointInstance(Class<T> type) { return type.cast(new Channel()); }
                }).build();
            server.addEndpoint(config);
        } catch(DeploymentException e) { throw new IllegalStateException(e); }
    }

    public class Channel extends Endpoint {
        @Override public void onOpen(Session session,EndpointConfig config) {
            session.setMaxIdleTimeout(10000);
            session.setMaxTextMessageBufferSize(256);
            session.getAsyncRemote().setSendTimeout(5000);
            session.addMessageHandler(String.class,text->{
                try {
                    var client=clients.get(session);
                    if(client==null) {
                        var grant=relay.take(text);
                        if(grant==null || !clock.instant().isBefore(grant.expires()) || !valid(grant)) {
                            close(session); return;
                        }
                        session.setMaxIdleTimeout(90000);
                        session.getUserProperties().put("org.apache.tomcat.websocket.READ_IDLE_TIMEOUT_MS",90000L);
                        clients.put(session,new Client(grant,session));
                        session.getAsyncRemote().sendText("READY");
                    } else if("PING".equals(text) && valid(client.grant())) session.getAsyncRemote().sendText("PONG");
                    else close(session);
                } catch(Exception ignored) { close(session); }
            });
        }
        @Override public void onClose(Session session,CloseReason reason) { clients.remove(session); }
        @Override public void onError(Session session,Throwable error) { close(session); }
    }

    private void close(Session session) {
        clients.remove(session);
        try { session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY,"Session ended")); }
        catch(Exception ignored) { /* disconnected */ }
    }

    @Scheduled(fixedDelay=5000)
    public void checkSessions() {
        for(var client:clients.values()) {
            try { if(!valid(client.grant())) close(client.session()); }
            catch(RuntimeException e) { close(client.session()); }
        }
    }

    public void hint(MessageRelay.Hint hint) {
        for(var client:clients.values()) {
            if(client.grant().user()!=hint.owner()) continue;
            try {
                if(!valid(client.grant())) { close(client.session()); continue; }
                client.session().getAsyncRemote().sendText(json.writeValueAsString(Map.of(
                        "eventId",hint.eventId(),"userSeq",hint.userSeq(),"type",hint.type())));
            } catch(Exception e) { close(client.session()); }
        }
    }
}
