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
    V get(String key);

    List<V> getAll(Collection<String> keys);

    void put(String key, V value);

    void put(String key, V value, Duration ttl);

    void delete(String key);

    void clear();

    Long ttlInSeconds(String key);

    void addToSet(String key, String member);

    void removeFromSet(String key, String member);

    Set<String> getSetMembers(String key);
}

