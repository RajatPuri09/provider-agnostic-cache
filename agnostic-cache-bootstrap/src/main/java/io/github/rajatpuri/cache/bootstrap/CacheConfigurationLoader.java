package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

final class CacheConfigurationLoader {
    private CacheConfigurationLoader() {
    }

    static CacheConfig load(Properties properties, Map<String, String> environment) {
        Objects.requireNonNull(properties, "properties");
        Objects.requireNonNull(environment, "environment");
        try {
            CacheConfig.Builder builder = CacheConfig.builder()
                    .enabled(booleanValue(properties, environment, "cache.enabled", "CACHE_ENABLED", true))
                    .namespace(value(properties, environment, "cache.namespace", "CACHE_NAMESPACE", CacheConfig.DEFAULT_NAMESPACE))
                    .provider(value(properties, environment, "cache.provider", "CACHE_PROVIDER", CacheConfig.DEFAULT_PROVIDER))
                    .serializer(value(properties, environment, "cache.serializer", "CACHE_SERIALIZER", CacheConfig.DEFAULT_SERIALIZER))
                    .failFast(booleanValue(properties, environment, "cache.failFast", "CACHE_FAIL_FAST", false))
                    .logFailures(booleanValue(properties, environment, "cache.logFailures", "CACHE_LOG_FAILURES", true))
                    .defaultTtl(durationValue(properties, environment, "cache.default.ttl", "CACHE_DEFAULT_TTL", CacheConfig.DEFAULT_TTL));
            for (String key : properties.stringPropertyNames()) {
                if (key.startsWith("cache.ttl.")) {
                    builder.cacheTtl(key.substring("cache.ttl.".length()), parseDuration(properties.getProperty(key)));
                } else {
                    builder.property(key, properties.getProperty(key));
                }
            }
            copyProviderProperty(builder, properties, environment, "cache.redis.host", "CACHE_REDIS_HOST");
            copyProviderProperty(builder, properties, environment, "cache.redis.port", "CACHE_REDIS_PORT");
            copyProviderProperty(builder, properties, environment, "cache.redis.timeoutMs", "CACHE_REDIS_TIMEOUT_MS");
            copyProviderProperty(builder, properties, environment, "cache.redis.ssl", "CACHE_REDIS_SSL");
            copyProviderProperty(builder, properties, environment, "cache.redis.auth.enabled", "CACHE_REDIS_AUTH_ENABLED");
            copyProviderProperty(builder, properties, environment, "cache.redis.auth.username", "CACHE_REDIS_AUTH_USERNAME");
            copyProviderProperty(builder, properties, environment, "cache.redis.auth.password", "CACHE_REDIS_AUTH_PASSWORD");
            copyProviderProperty(builder, properties, environment, "cache.redis.scanCount", "CACHE_REDIS_SCAN_COUNT");
            return builder.build();
        } catch (RuntimeException ex) {
            if (ex instanceof CacheConfigurationException) {
                throw ex;
            }
            throw new CacheConfigurationException("invalid cache configuration", ex);
        }
    }

    private static void copyProviderProperty(CacheConfig.Builder builder, Properties properties,
                                             Map<String, String> environment, String property, String env) {
        if (properties.containsKey(property)) {
            return;
        }
        String value = environment.get(env);
        if (value != null) {
            builder.property(property, value);
        }
    }

    private static String value(Properties properties, Map<String, String> environment, String property, String env, String defaultValue) {
        String fromProperties = properties.getProperty(property);
        if (fromProperties != null) {
            return fromProperties;
        }
        String fromEnvironment = environment.get(env);
        return fromEnvironment != null ? fromEnvironment : defaultValue;
    }

    private static boolean booleanValue(Properties properties, Map<String, String> environment, String property, String env, boolean defaultValue) {
        String value = value(properties, environment, property, env, Boolean.toString(defaultValue));
        if ("true".equalsIgnoreCase(value.trim())) {
            return true;
        }
        if ("false".equalsIgnoreCase(value.trim())) {
            return false;
        }
        throw new CacheConfigurationException(property + " must be true or false");
    }

    private static Duration durationValue(Properties properties, Map<String, String> environment, String property, String env, Duration defaultValue) {
        String value = value(properties, environment, property, env, null);
        return value == null ? defaultValue : parseDuration(value);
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
}

