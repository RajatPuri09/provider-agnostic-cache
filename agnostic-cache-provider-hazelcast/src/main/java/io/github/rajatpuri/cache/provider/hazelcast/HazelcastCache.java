package io.github.rajatpuri.cache.provider.hazelcast;

import com.hazelcast.core.HazelcastInstance;
import com.hazelcast.map.IMap;
import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheOperationException;
import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;
import io.github.rajatpuri.cache.spi.Ttl;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

final class HazelcastCache<V> implements Cache<V> {
    private final String cacheName;
    private final Class<V> valueType;
    private final CacheConfig config;
    private final CacheSerializer serializer;
    private final PhysicalNameCodec names;
    private final HazelcastCacheManager manager;
    private final IMap<String, byte[]> values;
    private final IMap<String, Set<String>> sets;
    private final ConcurrentMap<String, Long> expiresAtMillis = new ConcurrentHashMap<String, Long>();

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
            if (config.failFast()) {
                throw ex;
            }
            return null;
        } catch (RuntimeException ex) {
            throwOrMiss(ex);
            return null;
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
        List<V> result = new ArrayList<V>();
        for (String key : encodedKeys) {
            byte[] bytes = values.get(key);
            result.add(bytes == null ? null : deserialize(bytes));
        }
        return Collections.unmodifiableList(result);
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
            expiresAtMillis.put(encoded, System.currentTimeMillis() + ttlMillis);
        } catch (RuntimeException ex) {
            throwOrNoop(ex);
        }
    }

    @Override
    public void delete(String key) {
        manager.ensureOpen();
        String encoded = encodedKey(key);
        values.delete(encoded);
        expiresAtMillis.remove(encoded);
    }

    @Override
    public void clear() {
        manager.ensureOpen();
        values.clear();
        sets.clear();
        expiresAtMillis.clear();
    }

    @Override
    public Long ttlInSeconds(String key) {
        manager.ensureOpen();
        String encoded = encodedKey(key);
        if (!values.containsKey(encoded)) {
            expiresAtMillis.remove(encoded);
            return null;
        }
        Long expiresAt = expiresAtMillis.get(encoded);
        return expiresAt == null ? null : Ttl.ttlSecondsCeiling(expiresAt - System.currentTimeMillis());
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
        Set<String> members = sets.get(encodedKey(key));
        if (members == null) {
            return Collections.emptySet();
        }
        return Collections.unmodifiableSet(new HashSet<String>(members));
    }

    private void updateSet(String key, String member, boolean add) {
        manager.ensureOpen();
        String encoded = encodedKey(key);
        names.encodeSetMember(member);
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
    }

    private String encodedKey(String key) {
        return names.encodeUserKey(key);
    }

    private V deserialize(byte[] bytes) {
        return serializer.deserialize(bytes, valueType);
    }

    private void throwOrNoop(RuntimeException ex) {
        if (config.failFast()) {
            throw new CacheOperationException("Hazelcast cache operation failed", ex);
        }
    }

    private void throwOrMiss(RuntimeException ex) {
        if (config.failFast()) {
            throw new CacheOperationException("Hazelcast cache operation failed", ex);
        }
    }
}
