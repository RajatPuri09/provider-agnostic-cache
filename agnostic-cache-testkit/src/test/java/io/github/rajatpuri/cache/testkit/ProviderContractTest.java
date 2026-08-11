package io.github.rajatpuri.cache.testkit;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.noop.NoOpCacheManager;
import io.github.rajatpuri.cache.serializer.jdk.JdkCacheSerializer;
import io.github.rajatpuri.cache.spi.CacheProvider;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.ServiceLoader;
import java.util.UUID;

class ProviderContractTest {
    @Test
    void noOpSatisfiesNonStoringContract() {
        ProviderContract.verifyNoOp(NoOpCacheManager.create(CacheConfig.defaults()));
    }

    @Test
    void embeddedHazelcastSatisfiesStatefulContract() throws Exception {
        CacheConfig config = CacheConfig.builder()
                .provider("hazelcast")
                .serializer("jdk")
                .namespace("contract-" + UUID.randomUUID())
                .property("cache.hazelcast.mode", "embedded-local")
                .property("cache.hazelcast.instanceName", "contract-" + UUID.randomUUID())
                .property("cache.hazelcast.port", Integer.toString(freePort()))
                .property("cache.hazelcast.portAutoIncrement", "false")
                .property("cache.hazelcast.backupCount", "0")
                .build();

        CacheManager manager = provider("hazelcast").create(
                config, new EnvelopeCacheSerializer(new JdkCacheSerializer()));
        try {
            ProviderContract.verifyStateful(manager);
        } finally {
            manager.close();
        }
    }

    static CacheProvider provider(String id) {
        for (CacheProvider provider : ServiceLoader.load(CacheProvider.class)) {
            if (id.equals(provider.id())) {
                return provider;
            }
        }
        throw new AssertionError("provider not discovered: " + id);
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
