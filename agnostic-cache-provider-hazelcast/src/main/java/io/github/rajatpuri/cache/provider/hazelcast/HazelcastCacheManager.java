package io.github.rajatpuri.cache.provider.hazelcast;

import com.hazelcast.core.HazelcastInstance;
import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

final class HazelcastCacheManager implements CacheManager {
    private final CacheConfig config;
    private final CacheSerializer serializer;
    private final PhysicalNameCodec names;
    private final HazelcastInstance instance;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Map<String, Class<?>> registeredTypes = new ConcurrentHashMap<String, Class<?>>();
    private final Map<String, HazelcastCache<?>> caches = new ConcurrentHashMap<String, HazelcastCache<?>>();

    HazelcastCacheManager(CacheConfig config, CacheSerializer serializer, PhysicalNameCodec names, HazelcastInstance instance) {
        this.config = Objects.requireNonNull(config, "config");
        this.serializer = Objects.requireNonNull(serializer, "serializer");
        this.names = Objects.requireNonNull(names, "names");
        this.instance = Objects.requireNonNull(instance, "instance");
    }

    @Override
    public <V> Cache<V> getCache(String cacheName, Class<V> valueType) {
        ensureOpen();
        Objects.requireNonNull(valueType, "valueType");
        Class<?> existing = registeredTypes.putIfAbsent(cacheName, valueType);
        if (existing != null && !existing.equals(valueType)) {
            throw new IllegalStateException("cache '" + cacheName + "' is already registered for " + existing.getName());
        }
        HazelcastCache<?> cache = caches.computeIfAbsent(cacheName,
                name -> new HazelcastCache<V>(name, valueType, config, serializer, names, instance, this));
        return cast(cache);
    }

    void ensureOpen() {
        if (closed.get()) {
            throw new IllegalStateException("cache manager is closed");
        }
    }

    @Override
    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            instance.shutdown();
        }
    }

    @SuppressWarnings("unchecked")
    private static <V> Cache<V> cast(HazelcastCache<?> cache) {
        return (Cache<V>) cache;
    }
}

