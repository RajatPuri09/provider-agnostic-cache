package io.github.rajatpuri.cache.testkit;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheManager;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ProviderContract {
    private ProviderContract() {
    }

    static void verifyStateful(CacheManager manager) {
        Cache<String> primary = manager.getCache("primary", String.class);
        Cache<String> isolated = manager.getCache("isolated", String.class);

        assertNull(primary.get("missing"));
        assertEquals(Arrays.asList(null, null), primary.getAll(Arrays.asList("missing-a", "missing-b")));

        primary.put("alpha", "one", Duration.ofSeconds(5));
        primary.put("beta", "two", Duration.ofSeconds(5));
        assertEquals("one", primary.get("alpha"));
        assertEquals(Arrays.asList("two", null, "one"),
                primary.getAll(Arrays.asList("beta", "missing", "alpha")));
        Long ttl = primary.ttlInSeconds("alpha");
        assertTrue(ttl != null && ttl >= 1L && ttl <= 5L, "unexpected TTL " + ttl);

        primary.addToSet("roles", "reader");
        primary.addToSet("roles", "writer");
        primary.removeFromSet("roles", "reader");
        assertEquals(Collections.singleton("writer"), primary.getSetMembers("roles"));
        assertThrows(UnsupportedOperationException.class,
                () -> primary.getSetMembers("roles").add("mutate"));

        primary.delete("alpha");
        assertNull(primary.get("alpha"));
        isolated.put("survives", "yes", Duration.ofSeconds(5));
        primary.clear();
        assertNull(primary.get("beta"));
        assertTrue(primary.getSetMembers("roles").isEmpty());
        assertEquals("yes", isolated.get("survives"));

        assertThrows(IllegalStateException.class, () -> manager.getCache("primary", Integer.class));
        manager.close();
        assertTrue(manager.isClosed());
        assertThrows(IllegalStateException.class, () -> primary.get("after-close"));
    }

    static void verifyNoOp(CacheManager manager) {
        Cache<String> cache = manager.getCache("primary", String.class);

        cache.put("alpha", "one", Duration.ofSeconds(5));
        cache.addToSet("roles", "reader");
        assertNull(cache.get("alpha"));
        assertEquals(Arrays.asList(null, null), cache.getAll(Arrays.asList("alpha", "missing")));
        assertNull(cache.ttlInSeconds("alpha"));
        assertTrue(cache.getSetMembers("roles").isEmpty());
        assertThrows(IllegalStateException.class, () -> manager.getCache("primary", Integer.class));

        manager.close();
        assertTrue(manager.isClosed());
        assertThrows(IllegalStateException.class, () -> cache.get("after-close"));
    }
}
