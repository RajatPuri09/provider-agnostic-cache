package io.github.rajatpuri.cache;

/**
 * Owns cache resources and creates typed logical cache handles.
 */
public interface CacheManager extends AutoCloseable {
    <V> Cache<V> getCache(String cacheName, Class<V> valueType);

    boolean isClosed();

    @Override
    void close();
}

