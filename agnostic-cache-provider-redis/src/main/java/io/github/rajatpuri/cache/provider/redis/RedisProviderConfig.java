package io.github.rajatpuri.cache.provider.redis;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;

import java.util.Locale;
import java.util.Map;

final class RedisProviderConfig {
    static final String DEFAULT_HOST = "localhost";
    static final int DEFAULT_PORT = 6379;
    static final int DEFAULT_TIMEOUT_MS = 200;
    static final int DEFAULT_SCAN_COUNT = 250;

    private final String host;
    private final int port;
    private final int timeoutMs;
    private final boolean ssl;
    private final boolean authEnabled;
    private final String username;
    private final char[] password;
    private final int scanCount;

    private RedisProviderConfig(String host, int port, int timeoutMs, boolean ssl, boolean authEnabled,
                                String username, char[] password, int scanCount) {
        this.host = host;
        this.port = port;
        this.timeoutMs = timeoutMs;
        this.ssl = ssl;
        this.authEnabled = authEnabled;
        this.username = username;
        this.password = password;
        this.scanCount = scanCount;
    }

    static RedisProviderConfig from(CacheConfig config) {
        Map<String, String> properties = config.properties();
        String host = value(properties, "cache.redis.host", DEFAULT_HOST).trim();
        if (host.isEmpty()) {
            throw new CacheConfigurationException("cache.redis.host must not be blank");
        }
        int port = integer(properties, "cache.redis.port", DEFAULT_PORT, 1, 65535);
        int timeoutMs = integer(properties, "cache.redis.timeoutMs", DEFAULT_TIMEOUT_MS, 1, 60000);
        int scanCount = integer(properties, "cache.redis.scanCount", DEFAULT_SCAN_COUNT, 1, 10000);
        boolean ssl = bool(properties, "cache.redis.ssl", false);
        boolean authEnabled = bool(properties, "cache.redis.auth.enabled", false);
        String username = value(properties, "cache.redis.auth.username", "").trim();
        String password = value(properties, "cache.redis.auth.password", "");
        if (authEnabled && password.trim().isEmpty()) {
            throw new CacheConfigurationException("cache.redis.auth.password is required when authentication is enabled");
        }
        if (!authEnabled && (!username.isEmpty() || !password.isEmpty())) {
            throw new CacheConfigurationException("Redis authentication fields require cache.redis.auth.enabled=true");
        }
        return new RedisProviderConfig(host, port, timeoutMs, ssl, authEnabled, username,
                password.toCharArray(), scanCount);
    }

    String host() {
        return host;
    }

    int port() {
        return port;
    }

    int timeoutMs() {
        return timeoutMs;
    }

    boolean ssl() {
        return ssl;
    }

    boolean authEnabled() {
        return authEnabled;
    }

    String username() {
        return username;
    }

    char[] password() {
        return password.clone();
    }

    int scanCount() {
        return scanCount;
    }

    private static String value(Map<String, String> properties, String key, String defaultValue) {
        String value = properties.get(key);
        return value == null ? defaultValue : value;
    }

    private static int integer(Map<String, String> properties, String key, int defaultValue, int min, int max) {
        String text = value(properties, key, Integer.toString(defaultValue)).trim();
        try {
            int parsed = Integer.parseInt(text);
            if (parsed < min || parsed > max) {
                throw new CacheConfigurationException(key + " must be in " + min + ".." + max);
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new CacheConfigurationException(key + " must be an integer", ex);
        }
    }

    private static boolean bool(Map<String, String> properties, String key, boolean defaultValue) {
        String text = value(properties, key, Boolean.toString(defaultValue)).trim().toLowerCase(Locale.ROOT);
        if ("true".equals(text)) {
            return true;
        }
        if ("false".equals(text)) {
            return false;
        }
        throw new CacheConfigurationException(key + " must be true or false");
    }
}
