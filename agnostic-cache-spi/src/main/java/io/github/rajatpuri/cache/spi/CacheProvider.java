package io.github.rajatpuri.cache.spi;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;

/**
 * Provider plugin discovered through {@link java.util.ServiceLoader}.
 *
 * <p>Implementations must be thread-safe, expose a public no-argument constructor, and
 * perform no I/O or resource allocation in that constructor. The selected provider creates
 * resources only from {@link #create(CacheConfig, CacheSerializer)} and transfers ownership
 * of those resources to the returned manager.</p>
 */
public interface CacheProvider {
    /**
     * Returns the canonical lowercase provider ID used by {@code cache.provider}.
     */
    String id();

    /**
     * Creates a manager using the independently selected, envelope-aware serializer.
     *
     * @param config immutable effective configuration
     * @param serializer selected serializer, including framework envelope handling
     * @return an open cache manager that owns any created provider resources
     */
    CacheManager create(CacheConfig config, CacheSerializer serializer);
}

