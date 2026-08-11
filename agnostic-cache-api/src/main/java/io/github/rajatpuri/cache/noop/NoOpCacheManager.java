package io.github.rajatpuri.cache.noop;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Canonical no-op cache manager used when caching is disabled or startup falls back.
 */
public final class NoOpCacheManager implements CacheManager {
    private final CacheConfig config;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Map<String, Class<?>> registeredTypes = new ConcurrentHashMap<String, Class<?>>();
    private final Map<String, NoOpCache<?>> caches = new ConcurrentHashMap<String, NoOpCache<?>>();

    private NoOpCacheManager(CacheConfig config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    /** Creates an open no-op manager retaining the supplied effective configuration. */
    public static NoOpCacheManager create(CacheConfig config) {
        return new NoOpCacheManager(config);
    }

    /** Returns the immutable configuration associated with this no-op manager. */
    public CacheConfig config() {
        return config;
    }

    @Override
    public <V> Cache<V> getCache(String cacheName, Class<V> valueType) {
        NoOpValidation.ensureOpen(closed.get());
        NoOpValidation.requireCacheName(cacheName);
        Objects.requireNonNull(valueType, "valueType");
        Class<?> existing = registeredTypes.putIfAbsent(cacheName, valueType);
        if (existing != null && !existing.equals(valueType)) {
            throw new IllegalStateException("cache '" + cacheName + "' is already registered for " + existing.getName());
        }
        NoOpCache<?> cache = caches.computeIfAbsent(cacheName, name -> new NoOpCache<V>(name, valueType, this));
        return cast(cache);
    }

    boolean closed() {
        return closed.get();
    }

    @Override
    public boolean isClosed() {
        return closed.get();
    }

    @Override
    public void close() {
        closed.set(true);
    }

    @SuppressWarnings("unchecked")
    private static <V> Cache<V> cast(NoOpCache<?> cache) {
        return (Cache<V>) cache;
    }
}
