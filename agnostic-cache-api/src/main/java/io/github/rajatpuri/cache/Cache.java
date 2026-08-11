package io.github.rajatpuri.cache;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Typed synchronous cache operations for one logical cache name.
 *
 * @param <V> the top-level value type registered for this cache
 */
public interface Cache<V> {
    /**
     * Returns the cached value, or {@code null} when the key is absent.
     *
     * @param key nonblank cache key
     * @return the value or {@code null}
     */
    V get(String key);

    /**
     * Returns values aligned with the input iteration order, using {@code null} for misses.
     *
     * @param keys cache keys to read
     * @return an unmodifiable result list with one element per input key
     */
    List<V> getAll(Collection<String> keys);

    /**
     * Stores a value using the configured TTL for this logical cache.
     */
    void put(String key, V value);

    /**
     * Stores a value with a positive entry-specific TTL.
     */
    void put(String key, V value, Duration ttl);

    /** Removes a value when present. */
    void delete(String key);

    /** Removes values and string sets belonging only to this logical cache. */
    void clear();

    /**
     * Returns the positive remaining TTL rounded up to seconds, or {@code null} when unavailable.
     */
    Long ttlInSeconds(String key);

    /** Adds a string member to the set stored under {@code key}. */
    void addToSet(String key, String member);

    /** Removes a string member from the set stored under {@code key}. */
    void removeFromSet(String key, String member);

    /** Returns an unmodifiable snapshot of the set, or an empty set for a miss. */
    Set<String> getSetMembers(String key);
}

