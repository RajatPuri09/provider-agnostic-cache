package io.github.rajatpuri.cache.spi;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Objects;

public final class PhysicalNameCodec {
    private static final String PREFIX = "pacache:v1:";
    private final String namespace;
    private final String encodedNamespace;

    public PhysicalNameCodec(String namespace) {
        this.namespace = requireComponent("namespace", namespace, 128);
        this.encodedNamespace = encode(namespace);
    }

    public String namespace() {
        return namespace;
    }

    public String redisValueKey(String cacheName, String userKey) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":v:" + encodeKey(userKey);
    }

    public String redisSetKey(String cacheName, String userKey) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":s:" + encodeKey(userKey);
    }

    public String redisCachePrefix(String cacheName) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":";
    }

    public String hazelcastValuesMapName(String cacheName) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":values";
    }

    public String hazelcastSetsMapName(String cacheName) {
        return PREFIX + encodedNamespace + ":" + encodeCache(cacheName) + ":sets";
    }

    public String hazelcastValuesWildcard() {
        return PREFIX + encodedNamespace + ":*:values";
    }

    public String hazelcastSetsWildcard() {
        return PREFIX + encodedNamespace + ":*:sets";
    }

    public String encodeUserKey(String userKey) {
        return encodeKey(userKey);
    }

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

