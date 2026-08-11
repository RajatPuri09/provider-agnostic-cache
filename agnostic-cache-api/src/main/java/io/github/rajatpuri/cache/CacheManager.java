package io.github.rajatpuri.cache;

/**
 * Owns cache resources and creates typed logical cache handles.
 */
public interface CacheManager extends AutoCloseable {
    /**
     * Returns a typed handle for a logical cache. A name may be registered with only one
     * top-level value class for the lifetime of this manager.
     *
     * @throws IllegalStateException if the name has another registered type or the manager is closed
     */
    <V> Cache<V> getCache(String cacheName, Class<V> valueType);

    /** Returns whether this manager has released its resources. */
    boolean isClosed();

    /** Closes owned provider resources. Repeated calls have no additional effect. */
    @Override
    void close();
}

