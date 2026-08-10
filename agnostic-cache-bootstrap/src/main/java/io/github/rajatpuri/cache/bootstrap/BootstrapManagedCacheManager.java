package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheManager;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

final class BootstrapManagedCacheManager implements CacheManager {
    private final CacheManager delegate;
    private final AtomicBoolean closed = new AtomicBoolean();

    BootstrapManagedCacheManager(CacheManager delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    @Override
    public <V> Cache<V> getCache(String cacheName, Class<V> valueType) {
        if (closed.get()) {
            throw new IllegalStateException("cache manager is closed");
        }
        return delegate.getCache(cacheName, valueType);
    }

    @Override
    public boolean isClosed() {
        return closed.get() || delegate.isClosed();
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            delegate.close();
        }
    }
}

