package io.github.rajatpuri.cache.noop;

import io.github.rajatpuri.cache.Cache;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;

final class NoOpCache<V> implements Cache<V> {
    private final String cacheName;
    private final Class<V> valueType;
    private final NoOpCacheManager manager;

    NoOpCache(String cacheName, Class<V> valueType, NoOpCacheManager manager) {
        this.cacheName = cacheName;
        this.valueType = valueType;
        this.manager = manager;
    }

    String cacheName() {
        return cacheName;
    }

    @Override
    public V get(String key) {
        ensureUsable();
        NoOpValidation.requireKey(key);
        return null;
    }

    @Override
    public List<V> getAll(Collection<String> keys) {
        ensureUsable();
        NoOpValidation.requireKeys(keys);
        return Collections.unmodifiableList(new ArrayList<V>(Collections.nCopies(keys.size(), null)));
    }

    @Override
    public void put(String key, V value) {
        put(key, value, manager.config().ttlFor(cacheName));
    }

    @Override
    public void put(String key, V value, Duration ttl) {
        ensureUsable();
        NoOpValidation.requireKey(key);
        NoOpValidation.requireValue(valueType, value);
        NoOpValidation.requireTtl(ttl);
    }

    @Override
    public void delete(String key) {
        ensureUsable();
        NoOpValidation.requireKey(key);
    }

    @Override
    public void clear() {
        ensureUsable();
    }

    @Override
    public Long ttlInSeconds(String key) {
        ensureUsable();
        NoOpValidation.requireKey(key);
        return null;
    }

    @Override
    public void addToSet(String key, String member) {
        ensureUsable();
        NoOpValidation.requireKey(key);
        NoOpValidation.requireMember(member);
    }

    @Override
    public void removeFromSet(String key, String member) {
        ensureUsable();
        NoOpValidation.requireKey(key);
        NoOpValidation.requireMember(member);
    }

    @Override
    public Set<String> getSetMembers(String key) {
        ensureUsable();
        NoOpValidation.requireKey(key);
        return Collections.emptySet();
    }

    private void ensureUsable() {
        Objects.requireNonNull(manager, "manager");
        NoOpValidation.ensureOpen(manager.closed());
    }
}

