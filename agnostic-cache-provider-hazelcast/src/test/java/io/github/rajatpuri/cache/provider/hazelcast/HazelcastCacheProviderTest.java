package io.github.rajatpuri.cache.provider.hazelcast;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheProvider;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Properties;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HazelcastCacheProviderTest {
    @Test
    void embeddedLocalRoundTripsValuesAndPreservesBatchShape() {
        try (CacheManager manager = createManager()) {
            Cache<String> cache = manager.getCache("users", String.class);

            cache.put("a", "Ada");

            assertEquals("Ada", cache.get("a"));
            assertEquals(Arrays.asList("Ada", null, "Ada"), cache.getAll(Arrays.asList("a", "missing", "a")));
        }
    }

    @Test
    void deleteClearAndSetsAreScopedToLogicalCache() {
        try (CacheManager manager = createManager()) {
            Cache<String> users = manager.getCache("users", String.class);
            Cache<String> orders = manager.getCache("orders", String.class);

            users.put("a", "Ada");
            orders.put("a", "Order");
            users.addToSet("group", "one");
            users.addToSet("group", "two");
            users.removeFromSet("group", "one");

            assertEquals(Set.of("two"), users.getSetMembers("group"));
            users.delete("a");
            assertNull(users.get("a"));
            assertEquals("Order", orders.get("a"));

            users.clear();
            assertTrue(users.getSetMembers("group").isEmpty());
            assertEquals("Order", orders.get("a"));
        }
    }

    @Test
    void ttlUsesPerEntryExpiration() throws Exception {
        try (CacheManager manager = createManager()) {
            Cache<String> cache = manager.getCache("users", String.class);

            cache.put("a", "Ada", Duration.ofMillis(1500));

            Long ttl = cache.ttlInSeconds("a");
            assertTrue(ttl != null && ttl >= 1L && ttl <= 2L, "unexpected TTL " + ttl);
            Thread.sleep(2200L);
            assertNull(cache.get("a"));
            assertNull(cache.ttlInSeconds("a"));
        }
    }

    @Test
    void rejectsTypeConflictsAndWrongRawWrites() {
        try (CacheManager manager = createManager()) {
            manager.getCache("users", String.class);

            assertThrows(IllegalStateException.class, () -> manager.getCache("users", Integer.class));
            @SuppressWarnings({"rawtypes", "unchecked"})
            Cache raw = manager.getCache("raw", String.class);
            assertThrows(CacheSerializationException.class, () -> raw.put("a", 1));
        }
    }

    @Test
    void shutdownInvalidatesExistingCaches() {
        CacheManager manager = createManager();
        Cache<String> cache = manager.getCache("users", String.class);

        manager.close();

        assertTrue(manager.isClosed());
        assertThrows(IllegalStateException.class, () -> manager.getCache("orders", String.class));
        assertThrows(IllegalStateException.class, () -> cache.get("a"));
    }

    @Test
    void serviceDescriptorDiscoversHazelcastProvider() {
        boolean discovered = false;
        for (CacheProvider provider : ServiceLoader.load(CacheProvider.class)) {
            discovered = discovered || "hazelcast".equals(provider.id());
        }
        assertTrue(discovered);
    }

    @Test
    void sameCacheLookupReturnsSameInstance() {
        try (CacheManager manager = createManager()) {
            Cache<String> first = manager.getCache("users", String.class);
            Cache<String> second = manager.getCache("users", String.class);

            assertSame(first, second);
        }
    }

    @Test
    void bestEffortPolicySuppressesBackendFailuresAcrossOperations() {
        Cache<String> cache = failingManager(false).getCache("users", String.class);

        assertNull(cache.get("a"));
        assertEquals(Arrays.asList(null, null), cache.getAll(Arrays.asList("a", "b")));
        assertNull(cache.ttlInSeconds("a"));
        assertTrue(cache.getSetMembers("roles").isEmpty());
        assertDoesNotThrow(() -> cache.put("a", "Ada"));
        assertDoesNotThrow(() -> cache.delete("a"));
        assertDoesNotThrow(cache::clear);
        assertDoesNotThrow(() -> cache.addToSet("roles", "reader"));
        assertDoesNotThrow(() -> cache.removeFromSet("roles", "reader"));
    }

    @Test
    void failFastPolicyWrapsBackendFailures() {
        Cache<String> cache = failingManager(true).getCache("users", String.class);

        assertThrows(io.github.rajatpuri.cache.CacheOperationException.class, () -> cache.get("a"));
        assertThrows(io.github.rajatpuri.cache.CacheOperationException.class,
                () -> cache.getAll(Arrays.asList("a", "b")));
        assertThrows(io.github.rajatpuri.cache.CacheOperationException.class, () -> cache.put("a", "Ada"));
        assertThrows(io.github.rajatpuri.cache.CacheOperationException.class, cache::clear);
    }

    private static CacheManager createManager() {
        CacheConfig config = CacheConfig.builder()
                .namespace("test-" + UUID.randomUUID())
                .provider("hazelcast")
                .serializer("string")
                .defaultTtl(Duration.ofSeconds(5))
                .property("cache.hazelcast.port", Integer.toString(freePort()))
                .property("cache.hazelcast.portAutoIncrement", "false")
                .property("cache.hazelcast.backupCount", "0")
                .build();
        return new HazelcastCacheProvider().create(config, new EnvelopeCacheSerializer(new StringSerializer()));
    }

    @SuppressWarnings("unchecked")
    private static CacheManager failingManager(boolean failFast) {
        com.hazelcast.map.IMap<String, Object> map = (com.hazelcast.map.IMap<String, Object>) Proxy.newProxyInstance(
                HazelcastCacheProviderTest.class.getClassLoader(),
                new Class<?>[] {com.hazelcast.map.IMap.class},
                (proxy, method, arguments) -> {
                    if (method.getDeclaringClass().equals(Object.class)) {
                        return objectMethod(proxy, method.getName(), arguments);
                    }
                    throw new IllegalStateException("backend unavailable");
                });
        com.hazelcast.core.HazelcastInstance instance = (com.hazelcast.core.HazelcastInstance) Proxy.newProxyInstance(
                HazelcastCacheProviderTest.class.getClassLoader(),
                new Class<?>[] {com.hazelcast.core.HazelcastInstance.class},
                (proxy, method, arguments) -> {
                    if ("getMap".equals(method.getName())) {
                        return map;
                    }
                    if ("shutdown".equals(method.getName())) {
                        return null;
                    }
                    if (method.getDeclaringClass().equals(Object.class)) {
                        return objectMethod(proxy, method.getName(), arguments);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        CacheConfig config = CacheConfig.builder()
                .namespace("failure")
                .provider("hazelcast")
                .serializer("string")
                .failFast(failFast)
                .logFailures(false)
                .build();
        return new HazelcastCacheManager(config, new EnvelopeCacheSerializer(new StringSerializer()),
                new io.github.rajatpuri.cache.spi.PhysicalNameCodec(config.namespace()), instance);
    }

    private static Object objectMethod(Object proxy, String methodName, Object[] arguments) {
        if ("toString".equals(methodName)) {
            return "failing-proxy";
        }
        if ("hashCode".equals(methodName)) {
            return System.identityHashCode(proxy);
        }
        if ("equals".equals(methodName)) {
            return proxy == arguments[0];
        }
        throw new UnsupportedOperationException(methodName);
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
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
            return String.valueOf(value).getBytes(StandardCharsets.UTF_8);
        }

        @Override
        public <V> V deserialize(byte[] payload, Class<V> valueType) {
            return valueType.cast(new String(payload, StandardCharsets.UTF_8));
        }
    }
}
