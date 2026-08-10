package io.github.rajatpuri.cache;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CacheConfigTest {
    @Test
    void defaultsAreUsableAndCanonical() {
        CacheConfig config = CacheConfig.defaults();

        assertTrue(config.isEnabled());
        assertEquals("default", config.namespace());
        assertEquals("noop", config.provider());
        assertEquals("jdk", config.serializer());
        assertEquals(Duration.ofMinutes(5), config.ttlFor("users"));
    }

    @Test
    void builderCreatesImmutableMapsAndResolvesPerCacheTtl() {
        CacheConfig config = CacheConfig.builder()
                .namespace("tenant-a")
                .provider("NOOP")
                .serializer("JDK")
                .defaultTtl(Duration.ofSeconds(30))
                .cacheTtl("users", Duration.ofSeconds(2))
                .property("cache.redis.host", "localhost")
                .build();

        assertEquals("noop", config.provider());
        assertEquals("jdk", config.serializer());
        assertEquals(Duration.ofSeconds(2), config.ttlFor("users"));
        assertEquals(Duration.ofSeconds(30), config.ttlFor("orders"));
        assertThrows(UnsupportedOperationException.class, () -> config.cacheTtls().put("x", Duration.ofSeconds(1)));
        assertThrows(UnsupportedOperationException.class, () -> config.properties().put("x", "y"));
        assertEquals(Map.of("cache.redis.host", "localhost"), config.properties());
    }

    @Test
    void rejectsInvalidConfigInputs() {
        assertThrows(IllegalArgumentException.class, () -> CacheConfig.builder().namespace(" ").build());
        assertThrows(IllegalArgumentException.class, () -> CacheConfig.builder().provider("redis!").build());
        assertThrows(IllegalArgumentException.class, () -> CacheConfig.builder().serializer("1jdk").build());
        assertThrows(IllegalArgumentException.class, () -> CacheConfig.builder().defaultTtl(Duration.ZERO).build());
        assertThrows(IllegalArgumentException.class, () -> CacheConfig.builder().defaultTtl(CacheConfig.MAX_TTL.plusNanos(1)).build());
    }

    @Test
    void ttlMillisUsesCeilingConversion() {
        CacheConfig config = CacheConfig.defaults();

        assertEquals(1L, config.ttlMillisCeiling(Duration.ofNanos(1)));
        assertEquals(1L, config.ttlMillisCeiling(Duration.ofMillis(1)));
        assertEquals(1001L, config.ttlMillisCeiling(Duration.ofMillis(1000).plusNanos(1)));
    }
}
