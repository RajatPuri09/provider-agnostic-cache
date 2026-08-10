package io.github.rajatpuri.cache.provider.redis;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

final class RedisCacheManager implements CacheManager {
    private final CacheConfig config;
    private final CacheSerializer serializer;
    private final PhysicalNameCodec names;
    private final RedisCommands commands;
    private final int scanCount;
    private final Runnable closeResources;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Map<String, Class<?>> registeredTypes = new ConcurrentHashMap<String, Class<?>>();
    private final Map<String, RedisCache<?>> caches = new ConcurrentHashMap<String, RedisCache<?>>();

    RedisCacheManager(CacheConfig config, CacheSerializer serializer, PhysicalNameCodec names,
                      RedisCommands commands, int scanCount, Runnable closeResources) {
        this.config = Objects.requireNonNull(config, "config");
        this.serializer = Objects.requireNonNull(serializer, "serializer");
        this.names = Objects.requireNonNull(names, "names");
        this.commands = Objects.requireNonNull(commands, "commands");
        this.scanCount = scanCount;
        this.closeResources = Objects.requireNonNull(closeResources, "closeResources");
    }

    @Override
    public <V> Cache<V> getCache(String cacheName, Class<V> valueType) {
        ensureOpen();
        Objects.requireNonNull(valueType, "valueType");
        names.redisCachePrefix(cacheName);
        Class<?> existing = registeredTypes.putIfAbsent(cacheName, valueType);
        if (existing != null && !existing.equals(valueType)) {
            throw new IllegalStateException("cache '" + cacheName + "' is already registered for " + existing.getName());
        }
        RedisCache<?> cache = caches.computeIfAbsent(cacheName,
                name -> new RedisCache<V>(name, valueType, config, serializer, names, commands, scanCount, this));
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
            closeResources.run();
        }
    }

    @SuppressWarnings("unchecked")
    private static <V> Cache<V> cast(RedisCache<?> cache) {
        return (Cache<V>) cache;
    }
}
