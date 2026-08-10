package io.github.rajatpuri.cache;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Immutable effective cache configuration.
 */
public final class CacheConfig {
    public static final String DEFAULT_NAMESPACE = "default";
    public static final String DEFAULT_PROVIDER = "noop";
    public static final String DEFAULT_SERIALIZER = "jdk";
    public static final Duration DEFAULT_TTL = Duration.ofMinutes(5);
    public static final Duration MAX_TTL = Duration.ofDays(36500);

    private final boolean enabled;
    private final String namespace;
    private final String provider;
    private final String serializer;
    private final boolean failFast;
    private final boolean logFailures;
    private final Duration defaultTtl;
    private final Map<String, Duration> cacheTtls;
    private final Map<String, String> properties;

    private CacheConfig(Builder builder) {
        this.enabled = builder.enabled;
        this.namespace = CacheValidation.requireName("namespace", builder.namespace, 128);
        this.provider = CacheValidation.requirePluginId("provider", builder.provider);
        this.serializer = CacheValidation.requirePluginId("serializer", builder.serializer);
        this.failFast = builder.failFast;
        this.logFailures = builder.logFailures;
        this.defaultTtl = CacheValidation.requireTtl("defaultTtl", builder.defaultTtl);
        this.cacheTtls = immutableTtls(builder.cacheTtls);
        this.properties = Collections.unmodifiableMap(new TreeMap<String, String>(builder.properties));
    }

    public static Builder builder() {
        return new Builder();
    }

    public static CacheConfig defaults() {
        return builder().build();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String namespace() {
        return namespace;
    }

    public String provider() {
        return provider;
    }

    public String serializer() {
        return serializer;
    }

    public boolean failFast() {
        return failFast;
    }

    public boolean logFailures() {
        return logFailures;
    }

    public Duration defaultTtl() {
        return defaultTtl;
    }

    public Map<String, Duration> cacheTtls() {
        return cacheTtls;
    }

    public Map<String, String> properties() {
        return properties;
    }

    public Duration ttlFor(String cacheName) {
        CacheValidation.requireName("cacheName", cacheName, 128);
        return Optional.ofNullable(cacheTtls.get(cacheName)).orElse(defaultTtl);
    }

    public long ttlMillisCeiling(Duration ttl) {
        return CacheValidation.ttlMillisCeiling(ttl);
    }

    private static Map<String, Duration> immutableTtls(Map<String, Duration> source) {
        Map<String, Duration> result = new TreeMap<String, Duration>();
        for (Map.Entry<String, Duration> entry : source.entrySet()) {
            result.put(CacheValidation.requireName("cache TTL name", entry.getKey(), 128),
                    CacheValidation.requireTtl("cache TTL", entry.getValue()));
        }
        return Collections.unmodifiableMap(result);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof CacheConfig)) {
            return false;
        }
        CacheConfig that = (CacheConfig) other;
        return enabled == that.enabled
                && failFast == that.failFast
                && logFailures == that.logFailures
                && namespace.equals(that.namespace)
                && provider.equals(that.provider)
                && serializer.equals(that.serializer)
                && defaultTtl.equals(that.defaultTtl)
                && cacheTtls.equals(that.cacheTtls)
                && properties.equals(that.properties);
    }

    @Override
    public int hashCode() {
        return Objects.hash(enabled, namespace, provider, serializer, failFast, logFailures, defaultTtl, cacheTtls, properties);
    }

    public static final class Builder {
        private boolean enabled = true;
        private String namespace = DEFAULT_NAMESPACE;
        private String provider = DEFAULT_PROVIDER;
        private String serializer = DEFAULT_SERIALIZER;
        private boolean failFast;
        private boolean logFailures = true;
        private Duration defaultTtl = DEFAULT_TTL;
        private final Map<String, Duration> cacheTtls = new HashMap<String, Duration>();
        private final Map<String, String> properties = new HashMap<String, String>();

        private Builder() {
        }

        public Builder enabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        public Builder namespace(String namespace) {
            this.namespace = namespace;
            return this;
        }

        public Builder provider(String provider) {
            this.provider = provider;
            return this;
        }

        public Builder serializer(String serializer) {
            this.serializer = serializer;
            return this;
        }

        public Builder failFast(boolean failFast) {
            this.failFast = failFast;
            return this;
        }

        public Builder logFailures(boolean logFailures) {
            this.logFailures = logFailures;
            return this;
        }

        public Builder defaultTtl(Duration defaultTtl) {
            this.defaultTtl = defaultTtl;
            return this;
        }

        public Builder cacheTtl(String cacheName, Duration ttl) {
            this.cacheTtls.put(cacheName, ttl);
            return this;
        }

        public Builder property(String key, String value) {
            this.properties.put(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
            return this;
        }

        public CacheConfig build() {
            return new CacheConfig(this);
        }
    }
}

