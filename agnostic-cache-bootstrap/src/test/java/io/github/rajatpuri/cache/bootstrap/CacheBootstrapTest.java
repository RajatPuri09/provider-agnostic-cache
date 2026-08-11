package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.CacheManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CacheBootstrapTest {
    @AfterEach
    void tearDown() {
        CacheBootstrap.shutdown();
    }

    @Test
    void disabledCachingReturnsNoOpWithoutSpiSelection() {
        Properties properties = new Properties();
        properties.setProperty("cache.enabled", "false");
        properties.setProperty("cache.provider", "missing-provider");

        CacheManager manager = CacheBootstrap.start(properties, Collections.emptyMap());
        Cache<String> cache = manager.getCache("users", String.class);

        assertNull(cache.get("a"));
    }

    @Test
    void repeatedStartWithSameEffectiveConfigReturnsSameManager() {
        Properties properties = new Properties();
        properties.setProperty("cache.enabled", "false");

        CacheManager first = CacheBootstrap.start(properties, Collections.emptyMap());
        CacheManager second = CacheBootstrap.start(properties, Collections.emptyMap());

        assertSame(first, second);
    }

    @Test
    void activeBootstrapRejectsDifferentConfig() {
        Properties first = new Properties();
        first.setProperty("cache.enabled", "false");
        Properties second = new Properties();
        second.setProperty("cache.enabled", "false");
        second.setProperty("cache.namespace", "other");

        CacheBootstrap.start(first, Collections.emptyMap());

        assertThrows(IllegalStateException.class, () -> CacheBootstrap.start(second, Collections.emptyMap()));
    }

    @Test
    void directCloseRequiresBootstrapShutdownBeforeRestart() {
        Properties properties = new Properties();
        properties.setProperty("cache.enabled", "false");
        CacheManager manager = CacheBootstrap.start(properties, Collections.emptyMap());

        manager.close();

        assertThrows(IllegalStateException.class, () -> CacheBootstrap.start(properties, Collections.emptyMap()));
        CacheBootstrap.shutdown();
        CacheBootstrap.start(properties, Collections.emptyMap());
    }

    @Test
    void failFastMissingProviderThrowsConfigurationException() {
        Properties properties = new Properties();
        properties.setProperty("cache.provider", "missing-provider");
        properties.setProperty("cache.failFast", "true");

        assertThrows(CacheConfigurationException.class, () -> CacheBootstrap.start(properties, Collections.emptyMap()));
    }

    @Test
    void bestEffortMissingProviderFallsBackToNoOp() {
        Properties properties = new Properties();
        properties.setProperty("cache.provider", "missing-provider");

        CacheManager manager = CacheBootstrap.start(properties, Collections.emptyMap());

        assertNull(manager.getCache("users", String.class).get("a"));
    }

    @Test
    void selectsProviderAndSerializerByConfiguredId() {
        Properties properties = new Properties();
        properties.setProperty("cache.provider", "test-provider");
        properties.setProperty("cache.serializer", "test-serializer");

        CacheManager manager = CacheBootstrap.start(properties, Collections.emptyMap());

        assertNull(manager.getCache("users", String.class).get("a"));
    }

    @Test
    void environmentProvidesConfigurationWhenPropertyMissing() {
        Map<String, String> environment = new HashMap<String, String>();
        environment.put("CACHE_ENABLED", "false");
        environment.put("CACHE_NAMESPACE", "from-env");

        CacheManager manager = CacheBootstrap.start(new Properties(), environment);

        assertNull(manager.getCache("users", String.class).get("a"));
    }

    @Test
    void mapsRedisEnvironmentAliasesWithDocumentedPrecedence() {
        Properties properties = new Properties();
        properties.setProperty("cache.redis.port", "6380");
        Map<String, String> environment = new HashMap<String, String>();
        environment.put("CACHE_REDIS_HOST", "redis.internal");
        environment.put("CACHE_REDIS_PORT", "6381");
        environment.put("CACHE_REDIS_TIMEOUT_MS", "750");
        environment.put("CACHE_REDIS_AUTH_PASSWORD", "secret");

        io.github.rajatpuri.cache.CacheConfig config = CacheConfigurationLoader.load(properties, environment);

        assertEquals("redis.internal", config.properties().get("cache.redis.host"));
        assertEquals("6381", config.properties().get("cache.redis.port"));
        assertEquals("750", config.properties().get("cache.redis.timeoutMs"));
        assertEquals("secret", config.properties().get("cache.redis.auth.password"));
    }

    @Test
    void concurrentStartsReturnOneManagerInstance() throws Exception {
        Properties properties = new Properties();
        properties.setProperty("cache.enabled", "false");
        ExecutorService executor = Executors.newFixedThreadPool(8);
        try {
            List<Callable<CacheManager>> calls = new ArrayList<Callable<CacheManager>>();
            for (int index = 0; index < 24; index++) {
                calls.add(() -> CacheBootstrap.start(properties, Collections.emptyMap()));
            }
            List<Future<CacheManager>> futures = executor.invokeAll(calls);
            Set<CacheManager> managers = new HashSet<CacheManager>();
            for (Future<CacheManager> future : futures) {
                managers.add(future.get());
            }

            assertEquals(1, managers.size());
        } finally {
            executor.shutdownNow();
        }
    }
}

