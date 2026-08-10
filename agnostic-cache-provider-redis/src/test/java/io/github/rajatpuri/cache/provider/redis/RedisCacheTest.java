package io.github.rajatpuri.cache.provider.redis;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.CacheOperationException;
import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedisCacheTest {
    @Test
    void roundTripsAlignedBatchesTtlAndSets() {
        FakeRedisCommands commands = new FakeRedisCommands();
        try (CacheManager manager = manager(false, commands, new AtomicInteger())) {
            Cache<String> cache = manager.getCache("users", String.class);

            cache.put("a", "Ada", Duration.ofMillis(1500));
            cache.addToSet("roles", "admin");
            cache.addToSet("roles", "admin");

            assertEquals("Ada", cache.get("a"));
            assertEquals(Arrays.asList("Ada", null, "Ada"), cache.getAll(Arrays.asList("a", "missing", "a")));
            assertEquals(2L, cache.ttlInSeconds("a"));
            assertEquals(Set.of("admin"), cache.getSetMembers("roles"));
            assertThrows(UnsupportedOperationException.class, () -> cache.getSetMembers("roles").add("writer"));

            cache.removeFromSet("roles", "admin");
            cache.delete("a");
            assertNull(cache.get("a"));
            assertTrue(cache.getSetMembers("roles").isEmpty());
        }
    }

    @Test
    void clearUsesExactPrefixBatchesAndFallsBackToDel() {
        FakeRedisCommands commands = new FakeRedisCommands();
        commands.unlinkUnsupported = true;
        PhysicalNameCodec names = new PhysicalNameCodec("test");
        for (int index = 0; index < 1001; index++) {
            commands.values.put(names.redisValueKey("users", "key-" + index), bytes("value"));
        }
        commands.values.put(names.redisValueKey("orders", "keep"), bytes("order"));
        commands.sets.put(names.redisSetKey("users", "roles"), new HashSet<String>(Set.of("admin")));

        try (CacheManager manager = manager(false, commands, new AtomicInteger())) {
            manager.getCache("users", String.class).clear();
            assertEquals("order", new String(commands.values.get(names.redisValueKey("orders", "keep")), StandardCharsets.UTF_8));
            assertFalse(commands.values.keySet().stream().anyMatch(key -> key.startsWith(names.redisCachePrefix("users"))));
            assertFalse(commands.sets.keySet().stream().anyMatch(key -> key.startsWith(names.redisCachePrefix("users"))));
            assertEquals(2, commands.deleteBatches.size());
            assertTrue(commands.deleteBatches.stream().allMatch(size -> size <= 1000));
            assertEquals(names.redisCachePrefix("users") + "*", commands.lastScanPattern);
        }
    }

    @Test
    void appliesBestEffortAndFailFastRuntimePolicies() {
        FakeRedisCommands bestEffortCommands = new FakeRedisCommands();
        bestEffortCommands.fail = true;
        try (CacheManager manager = manager(false, bestEffortCommands, new AtomicInteger())) {
            Cache<String> cache = manager.getCache("users", String.class);
            assertNull(cache.get("a"));
            assertEquals(Arrays.asList(null, null), cache.getAll(Arrays.asList("a", "b")));
            assertNull(cache.ttlInSeconds("a"));
            assertTrue(cache.getSetMembers("roles").isEmpty());
            cache.put("a", "Ada");
            cache.delete("a");
            cache.clear();
            cache.addToSet("roles", "admin");
        }

        FakeRedisCommands failFastCommands = new FakeRedisCommands();
        failFastCommands.fail = true;
        try (CacheManager manager = manager(true, failFastCommands, new AtomicInteger())) {
            Cache<String> cache = manager.getCache("users", String.class);
            assertThrows(CacheOperationException.class, () -> cache.get("a"));
            assertThrows(CacheOperationException.class, () -> cache.put("a", "Ada"));
        }
    }

    @Test
    void handlesCorruptBackendBytesAccordingToPolicy() {
        PhysicalNameCodec names = new PhysicalNameCodec("test");
        FakeRedisCommands commands = new FakeRedisCommands();
        commands.values.put(names.redisValueKey("users", "a"), bytes("not-an-envelope"));

        try (CacheManager manager = manager(false, commands, new AtomicInteger())) {
            assertNull(manager.getCache("users", String.class).get("a"));
        }
        try (CacheManager manager = manager(true, commands, new AtomicInteger())) {
            assertThrows(CacheSerializationException.class, () -> manager.getCache("users", String.class).get("a"));
        }
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void enforcesTypesValidationAndIdempotentShutdown() {
        FakeRedisCommands commands = new FakeRedisCommands();
        AtomicInteger closes = new AtomicInteger();
        CacheManager manager = manager(false, commands, closes);
        Cache<String> first = manager.getCache("users", String.class);

        assertSame(first, manager.getCache("users", String.class));
        assertThrows(IllegalStateException.class, () -> manager.getCache("users", Integer.class));
        assertThrows(IllegalArgumentException.class, () -> first.get(" "));
        Cache raw = first;
        assertThrows(CacheSerializationException.class, () -> raw.put("a", 1));

        manager.close();
        manager.close();
        assertTrue(manager.isClosed());
        assertEquals(1, closes.get());
        assertThrows(IllegalStateException.class, () -> first.get("a"));
    }

    private static CacheManager manager(boolean failFast, FakeRedisCommands commands, AtomicInteger closes) {
        CacheConfig config = CacheConfig.builder()
                .namespace("test")
                .provider("redis")
                .serializer("string")
                .failFast(failFast)
                .logFailures(false)
                .defaultTtl(Duration.ofSeconds(5))
                .build();
        return new RedisCacheManager(config, new EnvelopeCacheSerializer(new StringSerializer()),
                new PhysicalNameCodec("test"), commands, 250, closes::incrementAndGet);
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static final class FakeRedisCommands implements RedisCommands {
        private final Map<String, byte[]> values = new HashMap<String, byte[]>();
        private final Map<String, Long> ttls = new HashMap<String, Long>();
        private final Map<String, Set<String>> sets = new HashMap<String, Set<String>>();
        private final List<Integer> deleteBatches = new ArrayList<Integer>();
        private boolean fail;
        private boolean unlinkUnsupported;
        private String lastScanPattern;

        @Override
        public byte[] get(String key) {
            checkFailure();
            return values.get(key);
        }

        @Override
        public List<byte[]> mget(List<String> keys) {
            checkFailure();
            List<byte[]> result = new ArrayList<byte[]>();
            for (String key : keys) {
                result.add(values.get(key));
            }
            return result;
        }

        @Override
        public void set(String key, byte[] value, long ttlMillis) {
            checkFailure();
            values.put(key, value);
            ttls.put(key, ttlMillis);
        }

        @Override
        public void delete(String key) {
            checkFailure();
            values.remove(key);
            ttls.remove(key);
        }

        @Override
        public Long pttl(String key) {
            checkFailure();
            return values.containsKey(key) ? ttls.get(key) : -2L;
        }

        @Override
        public void addToSet(String key, String member) {
            checkFailure();
            sets.computeIfAbsent(key, ignored -> new HashSet<String>()).add(member);
        }

        @Override
        public void removeFromSet(String key, String member) {
            checkFailure();
            Set<String> members = sets.get(key);
            if (members != null) {
                members.remove(member);
            }
        }

        @Override
        public Set<String> getSetMembers(String key) {
            checkFailure();
            return sets.getOrDefault(key, Collections.emptySet());
        }

        @Override
        public RedisScanPage scan(String cursor, String pattern, int count) {
            checkFailure();
            lastScanPattern = pattern;
            String prefix = pattern.substring(0, pattern.length() - 1);
            List<String> keys = new ArrayList<String>();
            values.keySet().stream().filter(key -> key.startsWith(prefix)).forEach(keys::add);
            sets.keySet().stream().filter(key -> key.startsWith(prefix)).forEach(keys::add);
            if (!keys.isEmpty()) {
                keys.add(keys.get(0));
            }
            return new RedisScanPage("0", true, keys);
        }

        @Override
        public void unlink(List<String> keys) {
            checkFailure();
            if (unlinkUnsupported) {
                throw new UnsupportedOperationException();
            }
            removeAll(keys);
        }

        @Override
        public void deleteAll(List<String> keys) {
            checkFailure();
            deleteBatches.add(keys.size());
            removeAll(keys);
        }

        private void removeAll(Collection<String> keys) {
            for (String key : keys) {
                values.remove(key);
                sets.remove(key);
                ttls.remove(key);
            }
        }

        private void checkFailure() {
            if (fail) {
                throw new IllegalStateException("backend unavailable");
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
            return bytes((String) value);
        }

        @Override
        public <V> V deserialize(byte[] payload, Class<V> valueType) {
            return valueType.cast(new String(payload, StandardCharsets.UTF_8));
        }
    }
}
