package io.github.rajatpuri.cache.provider.redis;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheOperationException;
import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;
import io.github.rajatpuri.cache.spi.Ttl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

final class RedisCache<V> implements Cache<V> {
    private static final Logger LOGGER = LoggerFactory.getLogger(RedisCache.class);
    private static final int MAX_DELETE_BATCH = 1000;

    private final String cacheName;
    private final Class<V> valueType;
    private final CacheConfig config;
    private final CacheSerializer serializer;
    private final PhysicalNameCodec names;
    private final RedisCommands commands;
    private final int scanCount;
    private final RedisCacheManager manager;

    RedisCache(String cacheName, Class<V> valueType, CacheConfig config, CacheSerializer serializer,
               PhysicalNameCodec names, RedisCommands commands, int scanCount, RedisCacheManager manager) {
        this.cacheName = cacheName;
        this.valueType = valueType;
        this.config = config;
        this.serializer = serializer;
        this.names = names;
        this.commands = commands;
        this.scanCount = scanCount;
        this.manager = manager;
    }

    @Override
    public V get(String key) {
        manager.ensureOpen();
        String physicalKey = names.redisValueKey(cacheName, key);
        try {
            byte[] bytes = commands.get(physicalKey);
            return bytes == null ? null : deserialize(bytes);
        } catch (CacheSerializationException ex) {
            return readSerializationFailure(ex);
        } catch (RuntimeException ex) {
            return readFailure("get", ex, null);
        }
    }

    @Override
    public List<V> getAll(Collection<String> keys) {
        manager.ensureOpen();
        Objects.requireNonNull(keys, "keys");
        List<String> physicalKeys = new ArrayList<String>();
        for (String key : keys) {
            physicalKeys.add(names.redisValueKey(cacheName, key));
        }
        if (physicalKeys.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            List<byte[]> bytes = commands.mget(physicalKeys);
            if (bytes.size() != physicalKeys.size()) {
                throw new IllegalStateException("Redis MGET returned an unexpected result count");
            }
            List<V> result = new ArrayList<V>(bytes.size());
            for (byte[] value : bytes) {
                if (value == null) {
                    result.add(null);
                } else {
                    try {
                        result.add(deserialize(value));
                    } catch (CacheSerializationException ex) {
                        result.add(readSerializationFailure(ex));
                    }
                }
            }
            return Collections.unmodifiableList(result);
        } catch (CacheSerializationException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            return readFailure("getAll", ex, alignedMisses(physicalKeys.size()));
        }
    }

    @Override
    public void put(String key, V value) {
        put(key, value, config.ttlFor(cacheName));
    }

    @Override
    public void put(String key, V value, Duration ttl) {
        manager.ensureOpen();
        String physicalKey = names.redisValueKey(cacheName, key);
        Ttl.requireApiTtl(ttl);
        byte[] bytes = serializer.serialize(value, valueType);
        try {
            commands.set(physicalKey, bytes, Ttl.millisCeiling(ttl));
        } catch (RuntimeException ex) {
            writeFailure("put", ex);
        }
    }

    @Override
    public void delete(String key) {
        manager.ensureOpen();
        String physicalKey = names.redisValueKey(cacheName, key);
        try {
            commands.delete(physicalKey);
        } catch (RuntimeException ex) {
            writeFailure("delete", ex);
        }
    }

    @Override
    public void clear() {
        manager.ensureOpen();
        String pattern = names.redisCachePrefix(cacheName) + "*";
        try {
            String cursor = "0";
            do {
                RedisScanPage page = commands.scan(cursor, pattern, scanCount);
                deleteBatches(new ArrayList<String>(new LinkedHashSet<String>(page.keys())));
                cursor = page.cursor();
                if (page.finished()) {
                    break;
                }
            } while (true);
        } catch (RuntimeException ex) {
            writeFailure("clear", ex);
        }
    }

    @Override
    public Long ttlInSeconds(String key) {
        manager.ensureOpen();
        String physicalKey = names.redisValueKey(cacheName, key);
        try {
            Long millis = commands.pttl(physicalKey);
            return millis == null || millis <= 0L ? null : Ttl.ttlSecondsCeiling(millis);
        } catch (RuntimeException ex) {
            return readFailure("ttl", ex, null);
        }
    }

    @Override
    public void addToSet(String key, String member) {
        mutateSet("addToSet", key, member, true);
    }

    @Override
    public void removeFromSet(String key, String member) {
        mutateSet("removeFromSet", key, member, false);
    }

    @Override
    public Set<String> getSetMembers(String key) {
        manager.ensureOpen();
        String physicalKey = names.redisSetKey(cacheName, key);
        try {
            return Collections.unmodifiableSet(new HashSet<String>(commands.getSetMembers(physicalKey)));
        } catch (RuntimeException ex) {
            return readFailure("getSetMembers", ex, Collections.emptySet());
        }
    }

    private void mutateSet(String operation, String key, String member, boolean add) {
        manager.ensureOpen();
        String physicalKey = names.redisSetKey(cacheName, key);
        names.encodeSetMember(member);
        try {
            if (add) {
                commands.addToSet(physicalKey, member);
            } else {
                commands.removeFromSet(physicalKey, member);
            }
        } catch (RuntimeException ex) {
            writeFailure(operation, ex);
        }
    }

    private void deleteBatches(List<String> keys) {
        for (int from = 0; from < keys.size(); from += MAX_DELETE_BATCH) {
            List<String> batch = keys.subList(from, Math.min(from + MAX_DELETE_BATCH, keys.size()));
            try {
                commands.unlink(batch);
            } catch (UnsupportedOperationException ex) {
                commands.deleteAll(batch);
            }
        }
    }

    private V deserialize(byte[] bytes) {
        return serializer.deserialize(bytes, valueType);
    }

    private V readSerializationFailure(CacheSerializationException ex) {
        if (config.failFast()) {
            throw ex;
        }
        log("deserialize", ex);
        return null;
    }

    private <T> T readFailure(String operation, RuntimeException ex, T fallback) {
        if (config.failFast()) {
            throw new CacheOperationException("Redis cache " + operation + " failed", ex);
        }
        log(operation, ex);
        return fallback;
    }

    private void writeFailure(String operation, RuntimeException ex) {
        if (config.failFast()) {
            throw new CacheOperationException("Redis cache " + operation + " failed", ex);
        }
        log(operation, ex);
    }

    private void log(String operation, RuntimeException ex) {
        if (config.logFailures()) {
            LOGGER.warn("Redis cache {} failed for logical cache {}: {}", operation, cacheName, ex.toString());
        }
    }

    private static <V> List<V> alignedMisses(int size) {
        return Collections.unmodifiableList(new ArrayList<V>(Collections.nCopies(size, null)));
    }
}
