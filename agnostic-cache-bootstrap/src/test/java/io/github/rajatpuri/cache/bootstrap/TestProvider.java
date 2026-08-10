package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.noop.NoOpCacheManager;
import io.github.rajatpuri.cache.spi.CacheProvider;
import io.github.rajatpuri.cache.spi.CacheSerializer;

public final class TestProvider implements CacheProvider {
    @Override
    public String id() {
        return "test-provider";
    }

    @Override
    public CacheManager create(CacheConfig config, CacheSerializer serializer) {
        if (!"test-serializer".equals(serializer.id())) {
            throw new IllegalStateException("unexpected serializer " + serializer.id());
        }
        return NoOpCacheManager.create(config);
    }
}

