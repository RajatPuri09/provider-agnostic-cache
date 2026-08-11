package io.github.rajatpuri.cache.provider.hazelcast;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HazelcastTopologyIT {
    @Test
    void twoTcpMembersShareValuesOverLoopback() throws Exception {
        int[] ports = freePorts(2);
        String cluster = "pacache-member-it-" + UUID.randomUUID();
        String namespace = "member-it-" + UUID.randomUUID();
        String members = endpoints(ports);

        try (CacheManager first = member(namespace, cluster, ports[0], members);
                CacheManager second = member(namespace, cluster, ports[1], members)) {
            Cache<String> writer = first.getCache("users", String.class);
            Cache<String> reader = second.getCache("users", String.class);

            writer.put("a", "Ada");

            assertEventually(() -> "Ada".equals(reader.get("a")), Duration.ofSeconds(10));
            Long readerTtl = reader.ttlInSeconds("a");
            assertTrue(readerTtl != null && readerTtl > 0L && readerTtl <= 30L,
                    "unexpected distributed TTL " + readerTtl);
        }
    }

    @Test
    void clientSharesDataAndClosingItDoesNotShutdownMember() throws Exception {
        int port = freePorts(1)[0];
        String cluster = "pacache-client-it-" + UUID.randomUUID();
        String namespace = "client-it-" + UUID.randomUUID();
        String address = "127.0.0.1:" + port;

        try (CacheManager member = member(namespace, cluster, port, address)) {
            Cache<String> memberCache = member.getCache("users", String.class);
            CacheManager client = client(namespace, cluster, address, 2_000);
            Cache<String> clientCache = client.getCache("users", String.class);

            clientCache.put("a", "Ada");
            assertEventually(() -> "Ada".equals(memberCache.get("a")), Duration.ofSeconds(5));

            client.close();
            assertThrows(IllegalStateException.class, () -> clientCache.get("a"));
            memberCache.put("b", "Bea");
            assertEquals("Bea", memberCache.get("b"));
        }
    }

    @Test
    void wrongClusterAndUnreachableAddressFailWithinConfiguredBound() throws Exception {
        int[] ports = freePorts(2);
        String cluster = "pacache-failure-it-" + UUID.randomUUID();
        String namespace = "failure-it-" + UUID.randomUUID();
        String memberAddress = "127.0.0.1:" + ports[0];

        try (CacheManager ignored = member(namespace, cluster, ports[0], memberAddress)) {
            assertBoundedFailure(() -> client(namespace, cluster + "-wrong", memberAddress, 1_200));
        }
        assertBoundedFailure(() -> client(namespace, cluster, "127.0.0.1:" + ports[1], 1_200));
    }

    private static void assertBoundedFailure(Supplier<CacheManager> startup) {
        long started = System.nanoTime();
        assertThrows(CacheConfigurationException.class, startup::get);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertTrue(elapsedMillis < 6_000, "startup took " + elapsedMillis + " ms");
    }

    private static CacheManager member(String namespace, String cluster, int port, String members) {
        CacheConfig config = baseConfig(namespace)
                .property("cache.hazelcast.mode", "member-tcp")
                .property("cache.hazelcast.instanceName", "member-" + port + "-" + UUID.randomUUID())
                .property("cache.hazelcast.clusterName", cluster)
                .property("cache.hazelcast.port", Integer.toString(port))
                .property("cache.hazelcast.portAutoIncrement", "false")
                .property("cache.hazelcast.members", members)
                .property("cache.hazelcast.connectionTimeoutMs", "500")
                .build();
        return new HazelcastCacheProvider().create(config, serializer());
    }

    private static CacheManager client(String namespace, String cluster, String addresses, int totalTimeoutMs) {
        CacheConfig config = baseConfig(namespace)
                .property("cache.hazelcast.mode", "client-tcp")
                .property("cache.hazelcast.instanceName", "client-" + UUID.randomUUID())
                .property("cache.hazelcast.clusterName", cluster)
                .property("cache.hazelcast.addresses", addresses)
                .property("cache.hazelcast.connectionTimeoutMs", "300")
                .property("cache.hazelcast.clusterConnectTimeoutMs", Integer.toString(totalTimeoutMs))
                .build();
        return new HazelcastCacheProvider().create(config, serializer());
    }

    private static CacheConfig.Builder baseConfig(String namespace) {
        return CacheConfig.builder()
                .namespace(namespace)
                .provider("hazelcast")
                .serializer("string")
                .defaultTtl(Duration.ofSeconds(30))
                .property("cache.hazelcast.backupCount", "0");
    }

    private static CacheSerializer serializer() {
        return new EnvelopeCacheSerializer(new StringSerializer());
    }

    private static String endpoints(int[] ports) {
        StringBuilder result = new StringBuilder();
        for (int port : ports) {
            if (result.length() > 0) {
                result.append(',');
            }
            result.append("127.0.0.1:").append(port);
        }
        return result.toString();
    }

    private static int[] freePorts(int count) throws IOException {
        ServerSocket[] sockets = new ServerSocket[count];
        int[] ports = new int[count];
        try {
            for (int i = 0; i < count; i++) {
                sockets[i] = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
                ports[i] = sockets[i].getLocalPort();
            }
            return ports;
        } finally {
            for (ServerSocket socket : sockets) {
                if (socket != null) {
                    socket.close();
                }
            }
        }
    }

    private static void assertEventually(Supplier<Boolean> condition, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.get()) {
                return;
            }
            Thread.sleep(100L);
        }
        assertTrue(condition.get(), "condition was not satisfied within " + timeout);
    }

    private static final class StringSerializer implements CacheSerializer {
        @Override
        public String id() {
            return "string";
        }

        @Override
        public boolean supports(Class<?> valueType) {
            return String.class.equals(valueType);
        }

        @Override
        public <V> byte[] serialize(V value, Class<V> valueType) {
            return String.valueOf(value).getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public <V> V deserialize(byte[] payload, Class<V> valueType) {
            return valueType.cast(new String(payload, StandardCharsets.UTF_8));
        }
    }
}
