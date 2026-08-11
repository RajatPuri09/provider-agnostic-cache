package io.github.rajatpuri.cache;

import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Immutable effective cache configuration.
 */
public final class CacheConfig {
    private static final Pattern URI_USER_INFO = Pattern.compile("([a-zA-Z][a-zA-Z0-9+.-]*://)[^/@\\s]+@");
    /** Default physical namespace. */
    public static final String DEFAULT_NAMESPACE = "default";
    /** Default provider, which performs no storage or plugin initialization. */
    public static final String DEFAULT_PROVIDER = "noop";
    /** Default serializer plugin ID. */
    public static final String DEFAULT_SERIALIZER = "jdk";
    /** Default value-entry TTL. */
    public static final Duration DEFAULT_TTL = Duration.ofMinutes(5);
    /** Largest TTL accepted by the public API. */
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
    private final Map<String, String> providerProperties;
    private final Map<String, String> diagnosticProperties;

    private CacheConfig(Builder builder) {
        this.enabled = builder.enabled;
        this.namespace = CacheValidation.requireName("namespace", builder.namespace, 128);
        this.provider = !builder.enabled && isBlank(builder.provider)
                ? ""
                : CacheValidation.requirePluginId("provider", builder.provider);
        this.serializer = CacheValidation.requirePluginId("serializer", builder.serializer);
        this.failFast = builder.failFast;
        this.logFailures = builder.logFailures;
        this.defaultTtl = CacheValidation.requireTtl("defaultTtl", builder.defaultTtl);
        this.cacheTtls = immutableTtls(builder.cacheTtls);
        this.properties = Collections.unmodifiableMap(new TreeMap<String, String>(builder.properties));
        this.providerProperties = selectedProviderProperties(this.provider, this.properties);
        this.diagnosticProperties = redactedProperties(this.properties);
    }

    /** Returns a builder initialized with framework defaults. */
    public static Builder builder() {
        return new Builder();
    }

    /** Returns the default enabled no-op configuration. */
    public static CacheConfig defaults() {
        return builder().build();
    }

    /** Returns whether caching is enabled. */
    public boolean isEnabled() {
        return enabled;
    }

    /** Returns the logical namespace used to isolate physical storage. */
    public String namespace() {
        return namespace;
    }

    /** Returns the canonical provider plugin ID. */
    public String provider() {
        return provider;
    }

    /** Returns the canonical serializer plugin ID. */
    public String serializer() {
        return serializer;
    }

    /** Returns whether startup and backend failures should be propagated. */
    public boolean failFast() {
        return failFast;
    }

    /** Returns whether suppressed failures may be logged. */
    public boolean logFailures() {
        return logFailures;
    }

    /** Returns the default value-entry TTL. */
    public Duration defaultTtl() {
        return defaultTtl;
    }

    /** Returns an unmodifiable map of per-cache TTL overrides. */
    public Map<String, Duration> cacheTtls() {
        return cacheTtls;
    }

    /** Returns an unmodifiable, sorted map of provider and source properties. */
    public Map<String, String> properties() {
        return properties;
    }

    /**
     * Returns selected-provider properties with the {@code cache.<provider>.} prefix removed.
     */
    public Map<String, String> providerProperties() {
        return providerProperties;
    }

    /** Returns an immutable property view safe for diagnostics and support output. */
    public Map<String, String> diagnosticProperties() {
        return diagnosticProperties;
    }

    /** Resolves the per-cache override or the default TTL. */
    public Duration ttlFor(String cacheName) {
        CacheValidation.requireName("cacheName", cacheName, 128);
        return Optional.ofNullable(cacheTtls.get(cacheName)).orElse(defaultTtl);
    }

    /** Validates and converts a TTL to milliseconds, rounding upward. */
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

    private static Map<String, String> selectedProviderProperties(String provider, Map<String, String> source) {
        if (provider.isEmpty() || "noop".equals(provider)) {
            return Collections.emptyMap();
        }
        String prefix = "cache." + provider + ".";
        Map<String, String> result = new TreeMap<String, String>();
        for (Map.Entry<String, String> entry : source.entrySet()) {
            if (entry.getKey().startsWith(prefix)) {
                result.put(entry.getKey().substring(prefix.length()), entry.getValue());
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, String> redactedProperties(Map<String, String> source) {
        Map<String, String> result = new TreeMap<String, String>();
        for (Map.Entry<String, String> entry : source.entrySet()) {
            String key = entry.getKey().toLowerCase(Locale.ROOT);
            String value = containsSecretName(key)
                    ? "<redacted>"
                    : redactUriUserInfo(entry.getValue());
            result.put(entry.getKey(), value);
        }
        return Collections.unmodifiableMap(result);
    }

    private static boolean containsSecretName(String key) {
        return key.contains("password") || key.contains("passwd") || key.contains("secret")
                || key.contains("token") || key.contains("credential") || key.contains("privatekey")
                || key.contains("apikey");
    }

    private static String redactUriUserInfo(String value) {
        Matcher matcher = URI_USER_INFO.matcher(value);
        return matcher.find() ? matcher.replaceAll("$1<redacted>@") : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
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

    /** Mutable builder for an immutable {@link CacheConfig}. */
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

        /** Sets whether caching is enabled. */
        public Builder enabled(boolean enabled) {
            this.enabled = enabled;
            return this;
        }

        /** Sets the physical storage namespace. */
        public Builder namespace(String namespace) {
            this.namespace = namespace;
            return this;
        }

        /** Sets the provider plugin ID. */
        public Builder provider(String provider) {
            this.provider = provider;
            return this;
        }

        /** Sets the serializer plugin ID. */
        public Builder serializer(String serializer) {
            this.serializer = serializer;
            return this;
        }

        /** Sets whether operational failures are propagated. */
        public Builder failFast(boolean failFast) {
            this.failFast = failFast;
            return this;
        }

        /** Sets whether suppressed failures may be logged. */
        public Builder logFailures(boolean logFailures) {
            this.logFailures = logFailures;
            return this;
        }

        /** Sets the default value-entry TTL. */
        public Builder defaultTtl(Duration defaultTtl) {
            this.defaultTtl = defaultTtl;
            return this;
        }

        /** Adds or replaces a per-cache TTL override. */
        public Builder cacheTtl(String cacheName, Duration ttl) {
            this.cacheTtls.put(cacheName, ttl);
            return this;
        }

        /** Adds or replaces a provider/source property. */
        public Builder property(String key, String value) {
            this.properties.put(Objects.requireNonNull(key, "key"), Objects.requireNonNull(value, "value"));
            return this;
        }

        /** Validates the accumulated values and creates an immutable configuration. */
        public CacheConfig build() {
            return new CacheConfig(this);
        }
    }
}

