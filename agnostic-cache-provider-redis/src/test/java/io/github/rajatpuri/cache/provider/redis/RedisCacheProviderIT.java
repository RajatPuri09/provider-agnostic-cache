package io.github.rajatpuri.cache.provider.redis;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class RedisCacheProviderIT {
    @Test
    void verifiesRealRedisTtlBatchSetsAndClearIsolation() throws Exception {
        boolean available;
        String reason = "Testcontainers could not discover a Docker environment";
        try {
            available = DockerClientFactory.instance().isDockerAvailable();
        } catch (RuntimeException ex) {
            available = false;
            reason = ex.toString();
        }
        if (!available) {
            if ("true".equalsIgnoreCase(System.getenv("CI"))) {
                fail("Docker is required for -Pintegration in CI: " + reason);
            }
            Assumptions.assumeTrue(false, "Skipping Redis integration tests: " + reason);
        }
        try (GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7.2-alpine"))
                .withExposedPorts(6379)) {
            redis.start();
            String namespace = "it-" + UUID.randomUUID();
            CacheConfig config = CacheConfig.builder()
                    .namespace(namespace)
                    .provider("redis")
                    .serializer("string")
                    .failFast(true)
                    .defaultTtl(Duration.ofSeconds(5))
                    .property("cache.redis.host", redis.getHost())
                    .property("cache.redis.port", redis.getMappedPort(6379).toString())
                    .property("cache.redis.timeoutMs", "5000")
                    .property("cache.redis.scanCount", "2")
                    .build();

            try (CacheManager manager = new RedisCacheProvider().create(config,
                    new EnvelopeCacheSerializer(new StringSerializer()))) {
                Cache<String> users = manager.getCache("users", String.class);
                Cache<String> orders = manager.getCache("orders", String.class);
                users.put("a", "Ada", Duration.ofMillis(350));
                users.put("b", "Bea");
                orders.put("a", "order");
                users.addToSet("roles", "admin");

                assertEquals(Arrays.asList("Ada", null, "Ada"), users.getAll(Arrays.asList("a", "missing", "a")));
                assertEquals(Set.of("admin"), users.getSetMembers("roles"));
                assertEquals(1L, users.ttlInSeconds("a"));

                Thread.sleep(650L);
                assertNull(users.get("a"));
                users.clear();
                assertNull(users.get("b"));
                assertTrue(users.getSetMembers("roles").isEmpty());
                assertEquals("order", orders.get("a"));
            }
        }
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
            if (!supports(valueType) || !valueType.isInstance(value)) {
                throw new CacheSerializationException("unsupported value");
            }
            return String.valueOf(value).getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public <V> V deserialize(byte[] payload, Class<V> valueType) {
            return valueType.cast(new String(payload, StandardCharsets.UTF_8));
        }
    }
}
