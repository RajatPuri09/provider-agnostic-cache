package io.github.rajatpuri.cache.spi;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Objects;

/**
 * Encodes namespaces, logical cache names, and user keys into collision-safe physical names.
 * Instances are immutable and thread-safe.
 */
public final class PhysicalNameCodec {
    private static final String PREFIX = "pacache:v1:";
    private final String namespace;
    private final String encodedNamespace;

    /** Creates a codec for a nonblank namespace of at most 128 UTF-8 bytes. */
    public PhysicalNameCodec(String namespace) {
        this.namespace = requireComponent("namespace", namespace, 128);
        this.encodedNamespace = encode(namespace);
    }

    /** Returns the unencoded logical namespace. */
    public String namespace() {
        return namespace;
    }

    /** Returns the physical Redis key for a typed value. */
    public String redisValueKey(String cacheName, String userKey) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":v:" + encodeKey(userKey);
    }

    /** Returns the physical Redis key for a string set. */
    public String redisSetKey(String cacheName, String userKey) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":s:" + encodeKey(userKey);
    }

    /** Returns the prefix shared by one logical Redis cache's values and sets. */
    public String redisCachePrefix(String cacheName) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":";
    }

    /** Returns the Hazelcast values map name for one logical cache. */
    public String hazelcastValuesMapName(String cacheName) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":values";
    }

    /** Returns the Hazelcast string-sets map name for one logical cache. */
    public String hazelcastSetsMapName(String cacheName) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":sets";
    }

    /** Returns the namespace-scoped wildcard for Hazelcast values map configuration. */
    public String hazelcastValuesWildcard() {
        return PREFIX + encodedNamespace + ":*:values";
    }

    /** Returns the namespace-scoped wildcard for Hazelcast sets map configuration. */
    public String hazelcastSetsWildcard() {
        return PREFIX + encodedNamespace + ":*:sets";
    }

    /** Encodes a validated user key for provider storage. */
    public String encodeUserKey(String userKey) {
        return encodeKey(userKey);
    }

    /** Validates and encodes a set member for name-limit enforcement. */
    public String encodeSetMember(String member) {
        return encode(requireComponent("member", member, 1024));
    }

    private static String encodeCache(String cacheName) {
        return encode(requireComponent("cacheName", cacheName, 128));
    }

    private static String encodeKey(String userKey) {
        return encode(requireComponent("userKey", userKey, 1024));
    }

    private static String requireComponent(String label, String value, int maxUtf8Bytes) {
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

    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}

