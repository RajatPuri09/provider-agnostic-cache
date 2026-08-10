package io.github.rajatpuri.cache.spi;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PhysicalNameCodecTest {
    @Test
    void encodesRedisAndHazelcastNamesWithSharedNamespaceRules() {
        PhysicalNameCodec codec = new PhysicalNameCodec("tenant a");

        assertEquals("pacache:v1:dGVuYW50IGE:dXNlcnM:v:ZW1haWxAZXhhbXBsZS5jb20",
                codec.redisValueKey("users", "email@example.com"));
        assertEquals("pacache:v1:dGVuYW50IGE:dXNlcnM:s:Z3JvdXA",
                codec.redisSetKey("users", "group"));
        assertEquals("pacache:v1:dGVuYW50IGE:dXNlcnM:values",
                codec.hazelcastValuesMapName("users"));
        assertEquals("pacache:v1:dGVuYW50IGE:dXNlcnM:sets",
                codec.hazelcastSetsMapName("users"));
        assertEquals("pacache:v1:dGVuYW50IGE:*:values", codec.hazelcastValuesWildcard());
        assertEquals("pacache:v1:dGVuYW50IGE:*:sets", codec.hazelcastSetsWildcard());
    }

    @Test
    void rejectsBlankAndOversizedComponents() {
        PhysicalNameCodec codec = new PhysicalNameCodec("tenant");

        assertThrows(IllegalArgumentException.class, () -> new PhysicalNameCodec(" "));
        assertThrows(IllegalArgumentException.class, () -> codec.redisValueKey(" ", "key"));
        assertThrows(IllegalArgumentException.class, () -> codec.redisValueKey("users", " "));
        assertThrows(IllegalArgumentException.class, () -> codec.redisValueKey(repeat("a", 129), "key"));
        assertThrows(IllegalArgumentException.class, () -> codec.redisValueKey("users", repeat("a", 1025)));
    }

    @Test
    void ttlHelpersUseRequiredRounding() {
        assertEquals(1L, Ttl.millisCeiling(Duration.ofNanos(1)));
        assertEquals(1001L, Ttl.millisCeiling(Duration.ofMillis(1000).plusNanos(1)));
        assertEquals(1L, Ttl.ttlSecondsCeiling(1L));
        assertEquals(1L, Ttl.ttlSecondsCeiling(1000L));
        assertEquals(2L, Ttl.ttlSecondsCeiling(1001L));
        assertNull(Ttl.ttlSecondsCeiling(null));
        assertNull(Ttl.ttlSecondsCeiling(0L));
    }

    private static String repeat(String value, int count) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < count; i++) {
            builder.append(value);
        }
        return builder.toString();
    }
}

