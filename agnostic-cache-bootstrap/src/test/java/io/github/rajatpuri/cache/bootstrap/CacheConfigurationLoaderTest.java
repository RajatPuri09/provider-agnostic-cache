package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CacheConfigurationLoaderTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void mergesEverySourceInDocumentedPrecedenceOrder() throws Exception {
        Path classpath = Files.createDirectory(temporaryDirectory.resolve("classpath"));
        write(classpath.resolve("application.properties"),
                "cache.namespace=application\ncache.redis.host=from-application\nignored=value\n");
        Path explicit = temporaryDirectory.resolve("explicit.properties");
        write(explicit, "cache.namespace=file\ncache.redis.port=6380\n");

        Properties caller = properties("cache.namespace", "caller", "cache.redis.timeoutMs", "700");
        Map<String, String> environment = new LinkedHashMap<String, String>();
        environment.put("CACHE_NAMESPACE", "environment");
        environment.put("CACHE_REDIS_SCAN_COUNT", "400");
        Properties system = properties("cache.config.file", explicit.toString(), "cache.namespace", "system");

        try (URLClassLoader loader = isolated(classpath)) {
            CacheConfig config = CacheConfigurationLoader.load(caller, environment, system, loader);

            assertEquals("system", config.namespace());
            assertEquals("from-application", config.properties().get("cache.redis.host"));
            assertEquals("6380", config.properties().get("cache.redis.port"));
            assertEquals("700", config.properties().get("cache.redis.timeoutMs"));
            assertEquals("400", config.properties().get("cache.redis.scanCount"));
            assertFalse(config.properties().containsKey("ignored"));
        }
        assertEquals("caller", caller.getProperty("cache.namespace"));
    }

    @Test
    void mergesMultipleApplicationResourcesBySortedUrl() throws Exception {
        Path first = Files.createDirectory(temporaryDirectory.resolve("a-first"));
        Path second = Files.createDirectory(temporaryDirectory.resolve("z-second"));
        write(first.resolve("application.properties"), "cache.namespace=first\n");
        write(second.resolve("application.properties"), "cache.namespace=second\n");

        try (URLClassLoader loader = new URLClassLoader(
                new URL[] {second.toUri().toURL(), first.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            CacheConfig config = CacheConfigurationLoader.load(
                    new Properties(), Collections.emptyMap(), new Properties(), loader);

            assertEquals("second", config.namespace());
        }
    }

    @Test
    void mapsAllDocumentedEnvironmentAliases() throws Exception {
        Map<String, String> environment = new LinkedHashMap<String, String>();
        environment.put("CACHE_ENABLED", "true");
        environment.put("CACHE_PROVIDER", "noop");
        environment.put("CACHE_SERIALIZER", "jdk");
        environment.put("CACHE_NAMESPACE", "environment-namespace");
        environment.put("CACHE_DEFAULT_TTL", "45s");
        environment.put("CACHE_FAIL_FAST", "false");
        environment.put("CACHE_LOG_FAILURES", "false");
        environment.put("CACHE_REDIS_HOST", "redis.internal");
        environment.put("CACHE_REDIS_PORT", "6380");
        environment.put("CACHE_REDIS_TIMEOUT_MS", "750");
        environment.put("CACHE_REDIS_SSL", "true");
        environment.put("CACHE_REDIS_AUTH_ENABLED", "true");
        environment.put("CACHE_REDIS_AUTH_USERNAME", "application");
        environment.put("CACHE_REDIS_AUTH_PASSWORD", "secret");
        environment.put("CACHE_REDIS_SCAN_COUNT", "500");
        environment.put("CACHE_HAZELCAST_MODE", "client-tcp");
        environment.put("CACHE_HAZELCAST_INSTANCE_NAME", "client-one");
        environment.put("CACHE_HAZELCAST_CLUSTER_NAME", "cluster-one");
        environment.put("CACHE_HAZELCAST_PORT", "5711");
        environment.put("CACHE_HAZELCAST_PORT_AUTO_INCREMENT", "false");
        environment.put("CACHE_HAZELCAST_CONNECTION_TIMEOUT_MS", "800");
        environment.put("CACHE_HAZELCAST_CLUSTER_CONNECT_TIMEOUT_MS", "1600");
        environment.put("CACHE_HAZELCAST_MEMBERS", "localhost:5711");
        environment.put("CACHE_HAZELCAST_ADDRESSES", "localhost:5711");
        environment.put("CACHE_HAZELCAST_BACKUP_COUNT", "2");
        environment.put("CACHE_HAZELCAST_MAX_ENTRIES", "2000");
        environment.put("CACHE_HAZELCAST_TTL_SECONDS", "60");
        environment.put("CACHE_HAZELCAST_EVICTION_POLICY", "LFU");
        environment.put("CACHE_HAZELCAST_MAX_SIZE_POLICY", "PER_NODE");

        try (URLClassLoader loader = isolated(temporaryDirectory)) {
            CacheConfig config = CacheConfigurationLoader.load(
                    new Properties(), environment, new Properties(), loader);

            assertEquals("environment-namespace", config.namespace());
            assertEquals(Duration.ofSeconds(45), config.defaultTtl());
            assertFalse(config.logFailures());
            assertEquals("750", config.properties().get("cache.redis.timeoutMs"));
            assertEquals("client-one", config.properties().get("cache.hazelcast.instanceName"));
            assertEquals("1600", config.properties().get("cache.hazelcast.clusterConnectTimeoutMs"));
            assertEquals("PER_NODE", config.properties().get("cache.hazelcast.maxSizePolicy"));
        }
    }

    @Test
    void canonicalEnvironmentNameWinsOverAliasAndDynamicTtlIsDecoded() throws Exception {
        String encodedCache = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("users.eu".getBytes(StandardCharsets.UTF_8));
        Map<String, String> environment = new LinkedHashMap<String, String>();
        environment.put("CACHE_NAMESPACE", "alias");
        environment.put("cache.namespace", "canonical");
        environment.put("CACHE_TTL__" + encodedCache, "PT2M");

        try (URLClassLoader loader = isolated(temporaryDirectory)) {
            CacheConfig config = CacheConfigurationLoader.load(
                    new Properties(), environment, new Properties(), loader);

            assertEquals("canonical", config.namespace());
            assertEquals(Duration.ofMinutes(2), config.ttlFor("users.eu"));
        }
    }

    @Test
    void handlesInvalidPerCacheTtlAccordingToFailurePolicy() throws Exception {
        Properties bestEffort = properties("cache.ttl.users", "tomorrow");
        Properties failFast = properties("cache.ttl.users", "tomorrow", "cache.failFast", "true");

        try (URLClassLoader loader = isolated(temporaryDirectory)) {
            CacheConfig ignored = CacheConfigurationLoader.load(
                    bestEffort, Collections.emptyMap(), new Properties(), loader);
            assertEquals(CacheConfig.DEFAULT_TTL, ignored.ttlFor("users"));
            assertThrows(CacheConfigurationException.class, () -> CacheConfigurationLoader.load(
                    failFast, Collections.emptyMap(), new Properties(), loader));
        }
    }

    @Test
    void rejectsUnknownAndNonStringCacheProperties() throws Exception {
        Properties unknown = properties("cache.redis.typo", "value");
        Properties nonString = new Properties();
        nonString.put("cache.enabled", Boolean.TRUE);

        try (URLClassLoader loader = isolated(temporaryDirectory)) {
            assertThrows(CacheConfigurationException.class, () -> CacheConfigurationLoader.load(
                    unknown, Collections.emptyMap(), new Properties(), loader));
            assertThrows(CacheConfigurationException.class, () -> CacheConfigurationLoader.load(
                    nonString, Collections.emptyMap(), new Properties(), loader));
        }
    }

    @Test
    void acceptsOnlyTheSelectedExternalProvidersNamespacedProperties() throws Exception {
        Properties selected = properties(
                "cache.provider", "acme",
                "cache.acme.endpoint", "https://cache.example");
        Properties unrelated = properties(
                "cache.provider", "acme",
                "cache.other.endpoint", "https://cache.example");

        try (URLClassLoader loader = isolated(temporaryDirectory)) {
            CacheConfig config = CacheConfigurationLoader.load(
                    selected, Collections.emptyMap(), new Properties(), loader);
            assertEquals("https://cache.example", config.providerProperties().get("endpoint"));
            assertThrows(CacheConfigurationException.class, () -> CacheConfigurationLoader.load(
                    unrelated, Collections.emptyMap(), new Properties(), loader));
        }
    }

    @Test
    void rejectsMissingAndAmbiguousExplicitResources() throws Exception {
        Properties missing = properties("cache.config.file", "classpath:missing.properties");
        Path first = Files.createDirectory(temporaryDirectory.resolve("first"));
        Path second = Files.createDirectory(temporaryDirectory.resolve("second"));
        write(first.resolve("duplicate.properties"), "cache.enabled=false\n");
        write(second.resolve("duplicate.properties"), "cache.enabled=false\n");
        Properties duplicate = properties("cache.config.file", "classpath:duplicate.properties");

        try (URLClassLoader empty = isolated(temporaryDirectory);
                URLClassLoader ambiguous = new URLClassLoader(
                        new URL[] {first.toUri().toURL(), second.toUri().toURL()},
                        ClassLoader.getPlatformClassLoader())) {
            assertThrows(CacheConfigurationException.class, () -> CacheConfigurationLoader.load(
                    new Properties(), Collections.emptyMap(), missing, empty));
            assertThrows(CacheConfigurationException.class, () -> CacheConfigurationLoader.load(
                    new Properties(), Collections.emptyMap(), duplicate, ambiguous));
        }
    }

    @Test
    void malformedPolicyControlsAlwaysFail() throws Exception {
        try (URLClassLoader loader = isolated(temporaryDirectory)) {
            for (String key : new String[] {"cache.enabled", "cache.failFast", "cache.logFailures"}) {
                Properties properties = properties(key, "sometimes");
                assertThrows(CacheConfigurationException.class, () -> CacheConfigurationLoader.load(
                        properties, Collections.emptyMap(), new Properties(), loader));
            }
        }
    }

    private static Properties properties(String... pairs) {
        Properties properties = new Properties();
        for (int index = 0; index < pairs.length; index += 2) {
            properties.setProperty(pairs[index], pairs[index + 1]);
        }
        return properties;
    }

    private static URLClassLoader isolated(Path classpath) throws Exception {
        return new URLClassLoader(new URL[] {classpath.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
    }

    private static void write(Path path, String content) throws Exception {
        Files.write(path, content.getBytes(StandardCharsets.ISO_8859_1));
    }
}
