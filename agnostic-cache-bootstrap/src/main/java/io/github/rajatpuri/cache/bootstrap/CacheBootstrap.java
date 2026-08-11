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
 *
 * <p>The bootstrap is thread-safe and maintains at most one active manager. Provider and
 * serializer plugins are selected deterministically from the thread context classloader.</p>
 */
public final class CacheBootstrap {
    private static final Object LOCK = new Object();
    private static State state = State.UNINITIALIZED;
    private static CacheConfig activeConfig;
    private static BootstrapManagedCacheManager activeManager;

    private CacheBootstrap() {
    }

    /**
     * Starts caching from supported environment variables and default values.
     *
     * @return the active manager
     */
    public static CacheManager start() {
        return start(new Properties());
    }

    /**
     * Starts caching with caller properties, supported environment variables, and JVM system properties.
     * Higher-precedence environment and system-property values override caller properties.
     * An identical effective configuration reuses the active manager; a different configuration
     * fails until {@link #shutdown()} is called.
     *
     * @param properties cache properties; never mutated
     * @return the active provider manager or a no-op manager under best-effort startup policy
     */
    public static CacheManager start(Properties properties) {
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = CacheBootstrap.class.getClassLoader();
        }
        CacheConfig config = CacheConfigurationLoader.load(
                properties, System.getenv(), System.getProperties(), classLoader);
        return start(config);
    }

    static CacheManager start(Properties properties, Map<String, String> environment) {
        Objects.requireNonNull(properties, "properties");
        Objects.requireNonNull(environment, "environment");
        CacheConfig config = CacheConfigurationLoader.load(properties, environment);
        return start(config);
    }

    private static CacheManager start(CacheConfig config) {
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

    /** Shuts down the active manager and permits a later restart. This method is idempotent. */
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

