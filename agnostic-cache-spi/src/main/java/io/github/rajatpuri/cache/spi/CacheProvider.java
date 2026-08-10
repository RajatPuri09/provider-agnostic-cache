package io.github.rajatpuri.cache.spi;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;

/**
 * Provider plugin discovered through Java ServiceLoader.
 */
public interface CacheProvider {
    String id();

    CacheManager create(CacheConfig config, CacheSerializer serializer);
}

