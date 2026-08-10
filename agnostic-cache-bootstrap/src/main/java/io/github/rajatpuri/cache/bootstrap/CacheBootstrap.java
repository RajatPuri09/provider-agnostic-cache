package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.noop.NoOpCacheManager;
import io.github.rajatpuri.cache.spi.CacheProvider;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;

import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Classloader-scoped bootstrap entry point for applications.
 */
public final class CacheBootstrap {
    private static final Object LOCK = new Object();
    private static State state = State.UNINITIALIZED;
    private static CacheConfig activeConfig;
    private static BootstrapManagedCacheManager activeManager;

    private CacheBootstrap() {
    }

    public static CacheManager start() {
        return start(new Properties());
    }

    public static CacheManager start(Properties properties) {
        return start(properties, System.getenv());
    }

    static CacheManager start(Properties properties, Map<String, String> environment) {
        Objects.requireNonNull(properties, "properties");
        Objects.requireNonNull(environment, "environment");
        CacheConfig config = CacheConfigurationLoader.load(properties, environment);
        synchronized (LOCK) {
            if (state == State.ACTIVE) {
                if (activeManager != null && activeManager.isClosed()) {
                    throw new IllegalStateException("active cache manager was closed directly; call CacheBootstrap.shutdown() before restarting");
                }
                if (!activeConfig.equals(config)) {
                    throw new IllegalStateException("CacheBootstrap is already active with a different effective configuration");
                }
                return activeManager;
            }
            if (state != State.UNINITIALIZED) {
                throw new IllegalStateException("CacheBootstrap is " + state);
            }
            state = State.INITIALIZING;
            try {
                CacheManager manager = createManager(config);
                activeConfig = config;
                activeManager = new BootstrapManagedCacheManager(manager);
                state = State.ACTIVE;
                return activeManager;
            } catch (RuntimeException ex) {
                activeConfig = null;
                activeManager = null;
                state = State.UNINITIALIZED;
                if (config.failFast()) {
                    if (ex instanceof CacheConfigurationException) {
                        throw ex;
                    }
                    throw new CacheConfigurationException("cache bootstrap failed", ex);
                }
                activeConfig = config;
                activeManager = new BootstrapManagedCacheManager(NoOpCacheManager.create(config));
                state = State.ACTIVE;
                return activeManager;
            }
        }
    }

    public static void shutdown() {
        BootstrapManagedCacheManager manager;
        synchronized (LOCK) {
            if (state == State.UNINITIALIZED) {
                return;
            }
            state = State.SHUTTING_DOWN;
            manager = activeManager;
            activeManager = null;
            activeConfig = null;
        }
        if (manager != null) {
            manager.close();
        }
        synchronized (LOCK) {
            state = State.UNINITIALIZED;
        }
    }

    static State state() {
        synchronized (LOCK) {
            return state;
        }
    }

    private static CacheManager createManager(CacheConfig config) {
        if (!config.isEnabled() || "noop".equals(config.provider())) {
            return NoOpCacheManager.create(config);
        }
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = CacheBootstrap.class.getClassLoader();
        }
        CacheSerializer serializer = new EnvelopeCacheSerializer(
                ServiceLoaderSelector.select(CacheSerializer.class, config.serializer(), classLoader));
        CacheProvider provider = ServiceLoaderSelector.select(CacheProvider.class, config.provider(), classLoader);
        return provider.create(config, serializer);
    }
}

