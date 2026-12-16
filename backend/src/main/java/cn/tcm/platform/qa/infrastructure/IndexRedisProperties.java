package cn.tcm.platform.qa.infrastructure;

import org.springframework.core.env.Environment;

/** Redis is transport/cache only; these settings do not enable any indexing worker. */
public record IndexRedisProperties(boolean cacheEnabled, boolean streamsEnabled, String namespace,
                                   Endpoint cache, Endpoint streams) {
    public record Endpoint(String host, int port, String username, String password, boolean ssl) {
        void validate() {
            if (host == null || !host.matches("[A-Za-z0-9.-]+|::1") || port < 1 || port > 65535
                || username == null || !username.matches("[A-Za-z0-9_-]{1,64}")
                || password == null || password.length() < 16)
                throw new IllegalArgumentException("Incomplete or invalid index Redis endpoint");
            if (!ssl && !loopback()) throw new IllegalArgumentException("Remote index Redis requires TLS");
        }
        private boolean loopback() { return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "::1".equals(host); }
        @Override public String toString() { return "RedisEndpoint[credentials=redacted]"; }
    }
    public IndexRedisProperties {
        if (namespace == null || !namespace.matches("[A-Za-z0-9_-]{1,64}"))
            throw new IllegalArgumentException("Invalid index Redis namespace");
        if (cacheEnabled) cache.validate();
        if (streamsEnabled) streams.validate();
        if (cacheEnabled && streamsEnabled && cache.port()==streams.port()
            && (cache.host().equalsIgnoreCase(streams.host()) || cache.loopback() && streams.loopback()))
            throw new IllegalArgumentException("Cache and Streams require separate Redis endpoints");
    }
    static IndexRedisProperties from(Environment e) {
        return new IndexRedisProperties(e.getProperty("tcm.index.redis.cache-enabled", Boolean.class, false),
            e.getProperty("tcm.index.redis.streams-enabled", Boolean.class, false),
            e.getProperty("tcm.index.redis.namespace", "tcm-rag"), endpoint(e,"cache",16379), endpoint(e,"streams",16380));
    }
    private static Endpoint endpoint(Environment e,String role,int port) {
        String p="tcm.index.redis."+role+".";
        return new Endpoint(e.getProperty(p+"host","127.0.0.1"),e.getProperty(p+"port",Integer.class,port),
            e.getProperty(p+"username",""),e.getProperty(p+"password",""),e.getProperty(p+"ssl",Boolean.class,false));
    }
}
