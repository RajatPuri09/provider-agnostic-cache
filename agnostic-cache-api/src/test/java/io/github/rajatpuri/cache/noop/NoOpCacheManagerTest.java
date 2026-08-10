package io.github.rajatpuri.cache.noop;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheSerializationException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NoOpCacheManagerTest {
    @Test
    void lookupIsStableForSameCacheAndType() {
        NoOpCacheManager manager = NoOpCacheManager.create(CacheConfig.defaults());

        Cache<String> first = manager.getCache("users", String.class);
        Cache<String> second = manager.getCache("users", String.class);

        assertSame(first, second);
    }

    @Test
    void rejectsCacheTypeConflicts() {
        NoOpCacheManager manager = NoOpCacheManager.create(CacheConfig.defaults());

        manager.getCache("users", String.class);

        assertThrows(IllegalStateException.class, () -> manager.getCache("users", Integer.class));
    }

    @Test
    void readsReturnMissesAndAlignedBatchResults() {
        Cache<String> cache = NoOpCacheManager.create(CacheConfig.defaults()).getCache("users", String.class);

        List<String> results = cache.getAll(Arrays.asList("a", "missing", "a"));

        assertNull(cache.get("a"));
        assertEquals(Arrays.asList(null, null, null), results);
        assertThrows(UnsupportedOperationException.class, () -> results.add("x"));
    }

    @Test
    void mutationsValidateInputsButDoNothing() {
        Cache<String> cache = NoOpCacheManager.create(CacheConfig.defaults()).getCache("users", String.class);

        cache.put("a", "Ada");
        cache.put("a", "Ada", Duration.ofMillis(1));
        cache.delete("a");
        cache.clear();

        assertThrows(IllegalArgumentException.class, () -> cache.put(" ", "Ada"));
        assertThrows(NullPointerException.class, () -> cache.put("a", null));
        assertThrows(IllegalArgumentException.class, () -> cache.put("a", "Ada", Duration.ZERO));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void rawWrongTypeWriteThrowsSerializationException() {
        Cache raw = NoOpCacheManager.create(CacheConfig.defaults()).getCache("users", String.class);

        assertThrows(CacheSerializationException.class, () -> raw.put("a", 17));
    }

    @Test
    void setsReturnImmutableEmptySnapshots() {
        Cache<String> cache = NoOpCacheManager.create(CacheConfig.defaults()).getCache("users", String.class);

        cache.addToSet("group", "member");
        cache.removeFromSet("group", "member");
        Set<String> members = cache.getSetMembers("group");

        assertTrue(members.isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> members.add("x"));
        assertThrows(IllegalArgumentException.class, () -> cache.addToSet("group", " "));
    }

    @Test
    void ttlAlwaysMisses() {
        Cache<String> cache = NoOpCacheManager.create(CacheConfig.defaults()).getCache("users", String.class);

        assertNull(cache.ttlInSeconds("a"));
    }

    @Test
    void closeIsIdempotentAndInvalidatesExistingCaches() {
        NoOpCacheManager manager = NoOpCacheManager.create(CacheConfig.defaults());
        Cache<String> cache = manager.getCache("users", String.class);

        manager.close();
        manager.close();

        assertTrue(manager.isClosed());
        assertThrows(IllegalStateException.class, () -> manager.getCache("orders", String.class));
        assertThrows(IllegalStateException.class, () -> cache.get("a"));
    }
}

