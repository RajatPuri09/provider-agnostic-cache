package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;

final class CacheConfigurationLoader {
    private static final Logger LOGGER = LoggerFactory.getLogger(CacheConfigurationLoader.class);
    private static final String APPLICATION_PROPERTIES = "application.properties";
    private static final String CONFIG_FILE = "cache.config.file";
    private static final String TTL_PREFIX = "cache.ttl.";
    private static final String TTL_ENV_PREFIX = "CACHE_TTL__";

    private static final Map<String, String> ENVIRONMENT_ALIASES = aliases();
    private static final Set<String> ALLOWED_PROPERTIES = allowedProperties();

    private CacheConfigurationLoader() {
    }

    static CacheConfig load(Properties callerProperties, Map<String, String> environment) {
        return load(callerProperties, environment, new Properties(), contextClassLoader());
    }

    static CacheConfig load(Properties callerProperties, Map<String, String> environment,
            Properties systemProperties, ClassLoader classLoader) {
        Objects.requireNonNull(callerProperties, "callerProperties");
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(systemProperties, "systemProperties");
        Objects.requireNonNull(classLoader, "classLoader");

        Map<String, String> merged = new LinkedHashMap<String, String>();
        for (URL resource : applicationResources(classLoader)) {
            LOGGER.debug("Loading cache configuration from {}", resource);
            merged.putAll(propertySource(load(resource), resource.toString()));
        }

        String explicitLocation = stringProperty(systemProperties, CONFIG_FILE);
        if (explicitLocation != null) {
            merged.putAll(loadExplicit(explicitLocation, classLoader));
        }
        merged.putAll(propertySource(callerProperties, "caller properties"));
        merged.putAll(environmentSource(environment));
        merged.putAll(propertySource(systemProperties, "system properties"));

        validateKnownProperties(merged.keySet(), value(merged, "cache.provider", CacheConfig.DEFAULT_PROVIDER));
        return parse(merged);
    }

    private static CacheConfig parse(Map<String, String> properties) {
        try {
            boolean enabled = booleanValue(properties, "cache.enabled", true);
            boolean failFast = booleanValue(properties, "cache.failFast", false);
            boolean logFailures = booleanValue(properties, "cache.logFailures", true);
            CacheConfig.Builder builder = CacheConfig.builder()
                    .enabled(enabled)
                    .namespace(value(properties, "cache.namespace", CacheConfig.DEFAULT_NAMESPACE))
                    .provider(value(properties, "cache.provider", CacheConfig.DEFAULT_PROVIDER))
                    .serializer(value(properties, "cache.serializer", CacheConfig.DEFAULT_SERIALIZER))
                    .failFast(failFast)
                    .logFailures(logFailures)
                    .defaultTtl(durationValue(properties, "cache.default.ttl", CacheConfig.DEFAULT_TTL));

            for (Map.Entry<String, String> entry : properties.entrySet()) {
                String key = entry.getKey();
                if (key.startsWith(TTL_PREFIX)) {
                    try {
                        builder.cacheTtl(key.substring(TTL_PREFIX.length()), parseDuration(entry.getValue()));
                    } catch (RuntimeException ex) {
                        if (failFast) {
                            throw ex;
                        }
                        if (logFailures) {
                            LOGGER.warn("Ignoring invalid TTL override for logical cache {}: {}",
                                    key.substring(TTL_PREFIX.length()), ex.getMessage());
                        }
                    }
                } else if (!CONFIG_FILE.equals(key)) {
                    builder.property(key, entry.getValue());
                }
            }
            return builder.build();
        } catch (RuntimeException ex) {
            if (ex instanceof CacheConfigurationException) {
                throw ex;
            }
            throw new CacheConfigurationException("invalid cache configuration", ex);
        }
    }

    private static List<URL> applicationResources(ClassLoader classLoader) {
        try {
            Enumeration<URL> resources = classLoader.getResources(APPLICATION_PROPERTIES);
            List<URL> ordered = Collections.list(resources);
            ordered.sort(Comparator.comparing(URL::toExternalForm));
            return ordered;
        } catch (IOException ex) {
            throw new CacheConfigurationException("failed to enumerate classpath application.properties", ex);
        }
    }

    private static Map<String, String> loadExplicit(String configuredLocation, ClassLoader classLoader) {
        String location = configuredLocation.trim();
        if (location.isEmpty()) {
            throw new CacheConfigurationException(CONFIG_FILE + " must not be blank");
        }
        if (location.startsWith("classpath:")) {
            String name = location.substring("classpath:".length());
            if (name.isEmpty()) {
                throw new CacheConfigurationException(CONFIG_FILE + " classpath resource must not be blank");
            }
            List<URL> matches = resources(classLoader, name);
            if (matches.size() != 1) {
                throw new CacheConfigurationException("classpath configuration '" + name
                        + "' resolved to " + matches.size() + " resources; expected exactly one");
            }
            return propertySource(load(matches.get(0)), matches.get(0).toString());
        }

        Path path;
        try {
            path = Paths.get(location).toAbsolutePath().normalize();
        } catch (RuntimeException ex) {
            throw new CacheConfigurationException("invalid cache configuration path", ex);
        }
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new CacheConfigurationException("cache configuration file is not readable: " + path);
        }
        try (InputStream input = Files.newInputStream(path)) {
            Properties loaded = new Properties();
            loaded.load(input);
            return propertySource(loaded, path.toString());
        } catch (IOException | IllegalArgumentException ex) {
            throw new CacheConfigurationException("failed to load cache configuration file " + path, ex);
        }
    }

    private static List<URL> resources(ClassLoader classLoader, String name) {
        try {
            List<URL> resources = Collections.list(classLoader.getResources(name));
            resources.sort(Comparator.comparing(URL::toExternalForm));
            return resources;
        } catch (IOException ex) {
            throw new CacheConfigurationException("failed to enumerate classpath configuration '" + name + "'", ex);
        }
    }

    private static Properties load(URL resource) {
        try (InputStream input = resource.openStream()) {
            Properties properties = new Properties();
            properties.load(input);
            return properties;
        } catch (IOException | IllegalArgumentException ex) {
            throw new CacheConfigurationException("failed to load cache configuration from " + resource, ex);
        }
    }

    private static Map<String, String> propertySource(Properties source, String description) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        for (Map.Entry<Object, Object> entry : source.entrySet()) {
            if (!(entry.getKey() instanceof String)) {
                continue;
            }
            String key = (String) entry.getKey();
            if (!key.startsWith("cache.")) {
                continue;
            }
            if (!(entry.getValue() instanceof String)) {
                throw new CacheConfigurationException(description + " contains a non-string value for " + key);
            }
            result.put(key, (String) entry.getValue());
        }
        for (String key : source.stringPropertyNames()) {
            if (key.startsWith("cache.")) {
                result.put(key, source.getProperty(key));
            }
        }
        return result;
    }

    private static Map<String, String> environmentSource(Map<String, String> environment) {
        Map<String, String> result = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> alias : ENVIRONMENT_ALIASES.entrySet()) {
            if (environment.containsKey(alias.getKey())) {
                result.put(alias.getValue(), requireEnvironmentValue(alias.getKey(), environment.get(alias.getKey())));
            }
        }
        for (Map.Entry<String, String> entry : environment.entrySet()) {
            String key = Objects.requireNonNull(entry.getKey(), "environment key");
            if (key.startsWith(TTL_ENV_PREFIX)) {
                String cacheName = decodeCacheName(key.substring(TTL_ENV_PREFIX.length()));
                result.put(TTL_PREFIX + cacheName, requireEnvironmentValue(key, entry.getValue()));
            } else if (key.startsWith("cache.")) {
                result.put(key, requireEnvironmentValue(key, entry.getValue()));
            }
        }
        return result;
    }

    private static String decodeCacheName(String encoded) {
        if (encoded.isEmpty()) {
            throw new CacheConfigurationException("dynamic cache TTL environment alias is missing a cache name");
        }
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(encoded);
            String decoded = new String(bytes, StandardCharsets.UTF_8);
            String canonical = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(decoded.getBytes(StandardCharsets.UTF_8));
            if (!canonical.equals(encoded)) {
                throw new IllegalArgumentException("non-canonical Base64 URL value");
            }
            return decoded;
        } catch (IllegalArgumentException ex) {
            throw new CacheConfigurationException("invalid dynamic cache TTL environment alias", ex);
        }
    }

    private static String requireEnvironmentValue(String key, String value) {
        if (value == null) {
            throw new CacheConfigurationException("environment value for " + key + " must be a string");
        }
        return value;
    }

    private static void validateKnownProperties(Set<String> keys, String selectedProvider) {
        String provider = selectedProvider.trim();
        boolean externalProvider = !provider.isEmpty()
                && !"noop".equals(provider)
                && !"redis".equals(provider)
                && !"hazelcast".equals(provider);
        String externalPrefix = "cache." + provider + ".";
        for (String key : keys) {
            if (ALLOWED_PROPERTIES.contains(key)) {
                continue;
            }
            if (key.startsWith(TTL_PREFIX) && key.length() > TTL_PREFIX.length()) {
                continue;
            }
            if (externalProvider && key.startsWith(externalPrefix) && key.length() > externalPrefix.length()) {
                continue;
            }
            throw new CacheConfigurationException("unknown cache property '" + key + "'");
        }
    }

    private static String stringProperty(Properties properties, String key) {
        Object value = properties.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String)) {
            throw new CacheConfigurationException("system properties contains a non-string value for " + key);
        }
        return (String) value;
    }

    private static String value(Map<String, String> properties, String property, String defaultValue) {
        String configured = properties.get(property);
        return configured == null ? defaultValue : configured;
    }

    private static boolean booleanValue(Map<String, String> properties, String property, boolean defaultValue) {
        String configured = value(properties, property, Boolean.toString(defaultValue)).trim();
        if ("true".equalsIgnoreCase(configured)) {
            return true;
        }
        if ("false".equalsIgnoreCase(configured)) {
            return false;
        }
        throw new CacheConfigurationException(property + " must be true or false");
    }

    private static Duration durationValue(Map<String, String> properties, String property, Duration defaultValue) {
        String configured = properties.get(property);
        return configured == null ? defaultValue : parseDuration(configured);
    }

    private static Duration parseDuration(String value) {
        String text = Objects.requireNonNull(value, "duration").trim().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            throw new CacheConfigurationException("duration must not be blank");
        }
        try {
            if (text.startsWith("p")) {
                return Duration.parse(text.toUpperCase(Locale.ROOT));
            }
            if (text.endsWith("ms")) {
                return Duration.ofMillis(Long.parseLong(text.substring(0, text.length() - 2)));
            }
            if (text.endsWith("s")) {
                return Duration.ofSeconds(Long.parseLong(text.substring(0, text.length() - 1)));
            }
            if (text.endsWith("m")) {
                return Duration.ofMinutes(Long.parseLong(text.substring(0, text.length() - 1)));
            }
            if (text.endsWith("h")) {
                return Duration.ofHours(Long.parseLong(text.substring(0, text.length() - 1)));
            }
            return Duration.ofSeconds(Long.parseLong(text));
        } catch (RuntimeException ex) {
            throw new CacheConfigurationException("invalid duration '" + value + "'", ex);
        }
    }

    private static Map<String, String> aliases() {
        Map<String, String> aliases = new LinkedHashMap<String, String>();
        aliases.put("CACHE_ENABLED", "cache.enabled");
        aliases.put("CACHE_PROVIDER", "cache.provider");
        aliases.put("CACHE_SERIALIZER", "cache.serializer");
        aliases.put("CACHE_NAMESPACE", "cache.namespace");
        aliases.put("CACHE_DEFAULT_TTL", "cache.default.ttl");
        aliases.put("CACHE_FAIL_FAST", "cache.failFast");
        aliases.put("CACHE_LOG_FAILURES", "cache.logFailures");
        aliases.put("CACHE_REDIS_HOST", "cache.redis.host");
        aliases.put("CACHE_REDIS_PORT", "cache.redis.port");
        aliases.put("CACHE_REDIS_TIMEOUT_MS", "cache.redis.timeoutMs");
        aliases.put("CACHE_REDIS_SSL", "cache.redis.ssl");
        aliases.put("CACHE_REDIS_AUTH_ENABLED", "cache.redis.auth.enabled");
        aliases.put("CACHE_REDIS_AUTH_USERNAME", "cache.redis.auth.username");
        aliases.put("CACHE_REDIS_AUTH_PASSWORD", "cache.redis.auth.password");
        aliases.put("CACHE_REDIS_SCAN_COUNT", "cache.redis.scanCount");
        aliases.put("CACHE_HAZELCAST_MODE", "cache.hazelcast.mode");
        aliases.put("CACHE_HAZELCAST_INSTANCE_NAME", "cache.hazelcast.instanceName");
        aliases.put("CACHE_HAZELCAST_CLUSTER_NAME", "cache.hazelcast.clusterName");
        aliases.put("CACHE_HAZELCAST_PORT", "cache.hazelcast.port");
        aliases.put("CACHE_HAZELCAST_PORT_AUTO_INCREMENT", "cache.hazelcast.portAutoIncrement");
        aliases.put("CACHE_HAZELCAST_CONNECTION_TIMEOUT_MS", "cache.hazelcast.connectionTimeoutMs");
        aliases.put("CACHE_HAZELCAST_CLUSTER_CONNECT_TIMEOUT_MS", "cache.hazelcast.clusterConnectTimeoutMs");
        aliases.put("CACHE_HAZELCAST_MEMBERS", "cache.hazelcast.members");
        aliases.put("CACHE_HAZELCAST_ADDRESSES", "cache.hazelcast.addresses");
        aliases.put("CACHE_HAZELCAST_BACKUP_COUNT", "cache.hazelcast.backupCount");
        aliases.put("CACHE_HAZELCAST_MAX_ENTRIES", "cache.hazelcast.maxEntries");
        aliases.put("CACHE_HAZELCAST_TTL_SECONDS", "cache.hazelcast.ttlSeconds");
        aliases.put("CACHE_HAZELCAST_EVICTION_POLICY", "cache.hazelcast.evictionPolicy");
        aliases.put("CACHE_HAZELCAST_MAX_SIZE_POLICY", "cache.hazelcast.maxSizePolicy");
        return Collections.unmodifiableMap(aliases);
    }

    private static Set<String> allowedProperties() {
        Set<String> allowed = new LinkedHashSet<String>(Arrays.asList(
                CONFIG_FILE,
                "cache.enabled", "cache.provider", "cache.serializer", "cache.namespace",
                "cache.default.ttl", "cache.failFast", "cache.logFailures",
                "cache.redis.host", "cache.redis.port", "cache.redis.timeoutMs", "cache.redis.ssl",
                "cache.redis.auth.enabled", "cache.redis.auth.username", "cache.redis.auth.password",
                "cache.redis.scanCount",
                "cache.hazelcast.mode", "cache.hazelcast.instanceName", "cache.hazelcast.clusterName",
                "cache.hazelcast.port", "cache.hazelcast.portAutoIncrement",
                "cache.hazelcast.connectionTimeoutMs", "cache.hazelcast.clusterConnectTimeoutMs",
                "cache.hazelcast.members", "cache.hazelcast.addresses", "cache.hazelcast.backupCount",
                "cache.hazelcast.maxEntries", "cache.hazelcast.ttlSeconds",
                "cache.hazelcast.evictionPolicy", "cache.hazelcast.maxSizePolicy"));
        return Collections.unmodifiableSet(allowed);
    }

    private static ClassLoader contextClassLoader() {
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        return classLoader == null ? CacheConfigurationLoader.class.getClassLoader() : classLoader;
    }
}
