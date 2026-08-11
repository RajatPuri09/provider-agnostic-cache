package io.github.rajatpuri.cache.provider.hazelcast;

import com.hazelcast.core.HazelcastInstance;
import com.hazelcast.core.EntryView;
import com.hazelcast.map.IMap;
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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;

final class HazelcastCache<V> implements Cache<V> {
    private static final Logger LOGGER = LoggerFactory.getLogger(HazelcastCache.class);

    private final String cacheName;
    private final Class<V> valueType;
    private final CacheConfig config;
    private final CacheSerializer serializer;
    private final PhysicalNameCodec names;
    private final HazelcastCacheManager manager;
    private final IMap<String, byte[]> values;
    private final IMap<String, Set<String>> sets;

    HazelcastCache(String cacheName, Class<V> valueType, CacheConfig config, CacheSerializer serializer,
                   PhysicalNameCodec names, HazelcastInstance instance, HazelcastCacheManager manager) {
        this.cacheName = cacheName;
        this.valueType = valueType;
        this.config = config;
        this.serializer = serializer;
        this.names = names;
        this.manager = manager;
        this.values = instance.getMap(names.hazelcastValuesMapName(cacheName));
        this.sets = instance.getMap(names.hazelcastSetsMapName(cacheName));
    }

    @Override
    public V get(String key) {
        manager.ensureOpen();
        String encoded = encodedKey(key);
        try {
            byte[] bytes = values.get(encoded);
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
        List<String> encodedKeys = new ArrayList<String>();
        for (String key : keys) {
            encodedKeys.add(encodedKey(key));
        }
        if (encodedKeys.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            Map<String, byte[]> stored = values.getAll(new HashSet<String>(encodedKeys));
            List<V> result = new ArrayList<V>(encodedKeys.size());
            for (String key : encodedKeys) {
                byte[] bytes = stored.get(key);
                if (bytes == null) {
                    result.add(null);
                } else {
                    try {
                        result.add(deserialize(bytes));
                    } catch (CacheSerializationException ex) {
                        result.add(readSerializationFailure(ex));
                    }
                }
            }
            return Collections.unmodifiableList(result);
        } catch (CacheSerializationException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            return readFailure("getAll", ex,
                    Collections.unmodifiableList(new ArrayList<V>(Collections.nCopies(encodedKeys.size(), null))));
        }
    }

    @Override
    public void put(String key, V value) {
        put(key, value, config.ttlFor(cacheName));
    }

    @Override
    public void put(String key, V value, Duration ttl) {
        manager.ensureOpen();
        String encoded = encodedKey(key);
        Ttl.requireApiTtl(ttl);
        byte[] bytes = serializer.serialize(value, valueType);
        try {
            long ttlMillis = Ttl.millisCeiling(ttl);
            values.set(encoded, bytes, ttlMillis, TimeUnit.MILLISECONDS);
        } catch (RuntimeException ex) {
            writeFailure("put", ex);
        }
    }

    @Override
    public void delete(String key) {
        manager.ensureOpen();
        String encoded = encodedKey(key);
        try {
            values.delete(encoded);
        } catch (RuntimeException ex) {
            writeFailure("delete", ex);
        }
    }

    @Override
    public void clear() {
        manager.ensureOpen();
        try {
            values.clear();
            sets.clear();
        } catch (RuntimeException ex) {
            writeFailure("clear", ex);
        }
    }

    @Override
    public Long ttlInSeconds(String key) {
        manager.ensureOpen();
        String encoded = encodedKey(key);
        try {
            EntryView<String, byte[]> entry = values.getEntryView(encoded);
            if (entry == null || entry.getExpirationTime() <= 0L) {
                return null;
            }
            return Ttl.ttlSecondsCeiling(entry.getExpirationTime() - System.currentTimeMillis());
        } catch (RuntimeException ex) {
            return readFailure("ttl", ex, null);
        }
    }

    @Override
    public void addToSet(String key, String member) {
        updateSet(key, member, true);
    }

    @Override
    public void removeFromSet(String key, String member) {
        updateSet(key, member, false);
    }

    @Override
    public Set<String> getSetMembers(String key) {
        manager.ensureOpen();
        try {
            Set<String> members = sets.get(encodedKey(key));
            if (members == null) {
                return Collections.emptySet();
            }
            return Collections.unmodifiableSet(new HashSet<String>(members));
        } catch (RuntimeException ex) {
            return readFailure("getSetMembers", ex, Collections.emptySet());
        }
    }

    private void updateSet(String key, String member, boolean add) {
        manager.ensureOpen();
        String encoded = encodedKey(key);
        names.encodeSetMember(member);
        try {
            sets.lock(encoded);
            try {
                Set<String> members = sets.get(encoded);
                Set<String> copy = members == null ? new HashSet<String>() : new HashSet<String>(members);
                if (add) {
                    copy.add(member);
                } else {
                    copy.remove(member);
                }
                sets.set(encoded, copy);
            } finally {
                sets.unlock(encoded);
            }
        } catch (RuntimeException ex) {
            writeFailure(add ? "addToSet" : "removeFromSet", ex);
        }
    }

    private String encodedKey(String key) {
        return names.encodeUserKey(key);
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
            throw new CacheOperationException("Hazelcast cache " + operation + " failed", ex);
        }
        log(operation, ex);
        return fallback;
    }

    private void writeFailure(String operation, RuntimeException ex) {
        if (config.failFast()) {
            throw new CacheOperationException("Hazelcast cache " + operation + " failed", ex);
        }
        log(operation, ex);
    }

    private void log(String operation, RuntimeException ex) {
        if (config.logFailures()) {
            LOGGER.warn("Hazelcast cache {} failed for logical cache {}: {}", operation, cacheName, ex.toString());
        }
    }
}
