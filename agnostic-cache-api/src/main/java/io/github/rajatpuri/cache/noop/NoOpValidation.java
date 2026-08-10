package io.github.rajatpuri.cache.noop;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheSerializationException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collection;
import java.util.Objects;

final class NoOpValidation {
    private NoOpValidation() {
    }

    static void ensureOpen(boolean closed) {
        if (closed) {
            throw new IllegalStateException("cache manager is closed");
        }
    }

    static String requireCacheName(String cacheName) {
        return requireText("cacheName", cacheName, 128);
    }

    static String requireKey(String key) {
        return requireText("key", key, 1024);
    }

    static String requireMember(String member) {
        return requireText("member", member, 1024);
    }

    static void requireKeys(Collection<String> keys) {
        Objects.requireNonNull(keys, "keys");
        for (String key : keys) {
            requireKey(key);
        }
    }

    static <V> void requireValue(Class<V> valueType, V value) {
        Objects.requireNonNull(valueType, "valueType");
        Objects.requireNonNull(value, "value");
        if (!valueType.isInstance(value)) {
            throw new CacheSerializationException("value is not assignable to " + valueType.getName());
        }
    }

    static Duration requireTtl(Duration ttl) {
        Objects.requireNonNull(ttl, "ttl");
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
        if (ttl.compareTo(CacheConfig.MAX_TTL) > 0) {
            throw new IllegalArgumentException("ttl exceeds " + CacheConfig.MAX_TTL);
        }
        return ttl;
    }

    private static String requireText(String label, String value, int maxUtf8Bytes) {
        Objects.requireNonNull(value, label);
        if (value.trim().isEmpty()) {
            throw new IllegalArgumentException(label + " must not be blank");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > maxUtf8Bytes) {
            throw new IllegalArgumentException(label + " exceeds " + maxUtf8Bytes + " UTF-8 bytes");
        }
        return value;
    }
}

