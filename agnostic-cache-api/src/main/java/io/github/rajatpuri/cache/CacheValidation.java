package io.github.rajatpuri.cache;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.Objects;
import java.util.regex.Pattern;

final class CacheValidation {
    private static final Pattern PLUGIN_ID = Pattern.compile("[a-z][a-z0-9-]{0,31}");

    private CacheValidation() {
    }

    static String requireName(String label, String value, int maxUtf8Bytes) {
        Objects.requireNonNull(value, label);
        if (value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + " must not be blank");
        }
        int length = value.getBytes(StandardCharsets.UTF_8).length;
        if (length > maxUtf8Bytes) {
            throw new IllegalArgumentException(label + " exceeds " + maxUtf8Bytes + " UTF-8 bytes");
        }
        return value;
    }

    static String requireKey(String key) {
        return requireName("key", key, 1024);
    }

    static String requirePluginId(String label, String value) {
        Objects.requireNonNull(value, label);
        String canonical = value.trim().toLowerCase(java.util.Locale.ROOT);
        if (!PLUGIN_ID.matcher(canonical).matches()) {
            throw new IllegalArgumentException(label + " must match [a-z][a-z0-9-]{0,31}");
        }
        return canonical;
    }

    static Duration requireTtl(String label, Duration ttl) {
        Objects.requireNonNull(ttl, label);
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException(label + " must be positive");
        }
        if (ttl.compareTo(CacheConfig.MAX_TTL) > 0) {
            throw new IllegalArgumentException(label + " exceeds " + CacheConfig.MAX_TTL);
        }
        ttlMillisCeiling(ttl);
        return ttl;
    }

    static long ttlMillisCeiling(Duration ttl) {
        requireTtlNoRecurse(ttl);
        BigInteger nanos = BigInteger.valueOf(ttl.getSeconds()).multiply(BigInteger.valueOf(1_000_000_000L))
                .add(BigInteger.valueOf(ttl.getNano()));
        BigInteger[] divided = nanos.divideAndRemainder(BigInteger.valueOf(1_000_000L));
        BigInteger millis = divided[1].signum() == 0 ? divided[0] : divided[0].add(BigInteger.ONE);
        if (millis.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException("ttl overflows milliseconds");
        }
        return millis.longValue();
    }

    static <V> void requireValue(Class<V> valueType, V value) {
        Objects.requireNonNull(valueType, "valueType");
        Objects.requireNonNull(value, "value");
        if (!valueType.isInstance(value)) {
            throw new CacheSerializationException("value is not assignable to " + valueType.getName());
        }
    }

    static void requireKeys(Collection<String> keys) {
        Objects.requireNonNull(keys, "keys");
        for (String key : keys) {
            requireKey(key);
        }
    }

    private static void requireTtlNoRecurse(Duration ttl) {
        Objects.requireNonNull(ttl, "ttl");
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
        if (ttl.compareTo(CacheConfig.MAX_TTL) > 0) {
            throw new IllegalArgumentException("ttl exceeds " + CacheConfig.MAX_TTL);
        }
    }
}

