package io.github.rajatpuri.cache.provider.hazelcast;

import com.hazelcast.client.config.ClientConfig;
import com.hazelcast.client.config.ClientConnectionStrategyConfig;
import com.hazelcast.client.config.ClientNetworkConfig;
import com.hazelcast.client.config.ConnectionRetryConfig;
import com.hazelcast.config.Config;
import com.hazelcast.config.EvictionConfig;
import com.hazelcast.config.EvictionPolicy;
import com.hazelcast.config.JoinConfig;
import com.hazelcast.config.MapConfig;
import com.hazelcast.config.MaxSizePolicy;
import com.hazelcast.config.NetworkConfig;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class HazelcastProviderConfig {
    private static final Pattern HOST_PORT = Pattern.compile("^([A-Za-z0-9.-]+):(\\d{1,5})$");
    private static final Pattern IPV6_PORT = Pattern.compile("^\\[([0-9A-Fa-f:.]+)]:(\\d{1,5})$");
    private static final int MAX_TIMEOUT_MS = 300_000;

    enum Mode {
        EMBEDDED_LOCAL("embedded-local"),
        MEMBER_TCP("member-tcp"),
        CLIENT_TCP("client-tcp");

        private final String id;

        Mode(String id) {
            this.id = id;
        }

        static Mode parse(String value) {
            for (Mode mode : values()) {
                if (mode.id.equals(value)) {
                    return mode;
                }
            }
            throw new CacheConfigurationException("unknown Hazelcast mode '" + value + "'");
        }

        String id() {
            return id;
        }
    }

    private final Mode mode;
    private final String instanceName;
    private final String clusterName;
    private final int port;
    private final boolean portAutoIncrement;
    private final int connectionTimeoutMs;
    private final int clusterConnectTimeoutMs;
    private final List<String> endpoints;
    private final int backupCount;
    private final int maxEntries;
    private final int ttlSeconds;
    private final EvictionPolicy evictionPolicy;
    private final MaxSizePolicy maxSizePolicy;

    private HazelcastProviderConfig(Mode mode, String instanceName, String clusterName, int port,
            boolean portAutoIncrement, int connectionTimeoutMs, int clusterConnectTimeoutMs,
            List<String> endpoints, int backupCount, int maxEntries, int ttlSeconds,
            EvictionPolicy evictionPolicy, MaxSizePolicy maxSizePolicy) {
        this.mode = mode;
        this.instanceName = instanceName;
        this.clusterName = clusterName;
        this.port = port;
        this.portAutoIncrement = portAutoIncrement;
        this.connectionTimeoutMs = connectionTimeoutMs;
        this.clusterConnectTimeoutMs = clusterConnectTimeoutMs;
        this.endpoints = endpoints;
        this.backupCount = backupCount;
        this.maxEntries = maxEntries;
        this.ttlSeconds = ttlSeconds;
        this.evictionPolicy = evictionPolicy;
        this.maxSizePolicy = maxSizePolicy;
    }

    static HazelcastProviderConfig parse(CacheConfig cacheConfig) {
        Map<String, String> properties = cacheConfig.properties();
        String modeValue = value(properties, "cache.hazelcast.mode", "embedded-local");
        Mode mode = Mode.parse(modeValue);
        String instanceName = value(properties, "cache.hazelcast.instanceName", "cache-instance");
        String configuredClusterName = trimToNull(properties.get("cache.hazelcast.clusterName"));
        String clusterName = configuredClusterName != null
                ? configuredClusterName
                : mode == Mode.EMBEDDED_LOCAL
                        ? "pacache-" + cacheConfig.namespace() + "-" + UUID.randomUUID()
                        : "dev";
        int port = integer(properties, "cache.hazelcast.port", 5701, 1, 65_535);
        boolean portAutoIncrement = bool(properties, "cache.hazelcast.portAutoIncrement", true);
        int connectionTimeoutMs = integer(properties, "cache.hazelcast.connectionTimeoutMs", 5_000, 1, MAX_TIMEOUT_MS);
        int clusterConnectTimeoutMs = integer(properties, "cache.hazelcast.clusterConnectTimeoutMs", 10_000, 1,
                MAX_TIMEOUT_MS);
        int backupCount = integer(properties, "cache.hazelcast.backupCount", 1, 0, 6);
        int maxEntries = integer(properties, "cache.hazelcast.maxEntries", 10_000, 1, Integer.MAX_VALUE);
        int ttlSeconds = integer(properties, "cache.hazelcast.ttlSeconds", 0, 0, Integer.MAX_VALUE);
        EvictionPolicy evictionPolicy = enumValue(properties, "cache.hazelcast.evictionPolicy", "LRU",
                EvictionPolicy.class);
        MaxSizePolicy maxSizePolicy = enumValue(properties, "cache.hazelcast.maxSizePolicy", "PER_NODE",
                MaxSizePolicy.class);

        String endpointProperty = mode == Mode.MEMBER_TCP
                ? "cache.hazelcast.members"
                : "cache.hazelcast.addresses";
        List<String> endpoints = mode == Mode.EMBEDDED_LOCAL
                ? Collections.emptyList()
                : endpoints(properties, endpointProperty);
        if (mode == Mode.CLIENT_TCP && connectionTimeoutMs > clusterConnectTimeoutMs) {
            throw new CacheConfigurationException(
                    "cache.hazelcast.connectionTimeoutMs must not exceed cache.hazelcast.clusterConnectTimeoutMs");
        }

        return new HazelcastProviderConfig(mode, instanceName, clusterName, port, portAutoIncrement,
                connectionTimeoutMs, clusterConnectTimeoutMs, endpoints, backupCount, maxEntries,
                ttlSeconds, evictionPolicy, maxSizePolicy);
    }

    Mode mode() {
        return mode;
    }

    List<String> endpoints() {
        return endpoints;
    }

    int connectionTimeoutMs() {
        return connectionTimeoutMs;
    }

    int clusterConnectTimeoutMs() {
        return clusterConnectTimeoutMs;
    }

    Config memberConfig(PhysicalNameCodec names) {
        if (mode == Mode.CLIENT_TCP) {
            throw new IllegalStateException("client mode does not create a member configuration");
        }
        Config config = new Config();
        config.setInstanceName(instanceName);
        config.setClusterName(clusterName);

        NetworkConfig network = config.getNetworkConfig();
        network.setPort(port);
        network.setPortAutoIncrement(portAutoIncrement);
        JoinConfig join = network.getJoin();
        disableDiscovery(join);
        if (mode == Mode.MEMBER_TCP) {
            join.getTcpIpConfig()
                    .setConnectionTimeoutSeconds(Math.max(1, (connectionTimeoutMs + 999) / 1_000))
                    .setMembers(endpoints)
                    .setEnabled(true);
            bindLoopbackTestMember(network);
        }

        addMapConfig(config, names.hazelcastValuesWildcard());
        addMapConfig(config, names.hazelcastSetsWildcard());
        return config;
    }

    ClientConfig clientConfig() {
        if (mode != Mode.CLIENT_TCP) {
            throw new IllegalStateException("member mode does not create a client configuration");
        }
        ClientConfig config = new ClientConfig();
        config.setInstanceName(instanceName);
        config.setClusterName(clusterName);

        ClientNetworkConfig network = config.getNetworkConfig();
        network.setAddresses(endpoints);
        network.setConnectionTimeout(connectionTimeoutMs);
        network.getAutoDetectionConfig().setEnabled(false);
        network.getAwsConfig().setEnabled(false);
        network.getGcpConfig().setEnabled(false);
        network.getAzureConfig().setEnabled(false);
        network.getKubernetesConfig().setEnabled(false);
        network.getEurekaConfig().setEnabled(false);
        network.getCloudConfig().setEnabled(false);
        network.getDiscoveryConfig().getDiscoveryStrategyConfigs().clear();

        ConnectionRetryConfig retry = new ConnectionRetryConfig()
                .setClusterConnectTimeoutMillis(clusterConnectTimeoutMs)
                .setInitialBackoffMillis(Math.min(1_000, clusterConnectTimeoutMs))
                .setMaxBackoffMillis(Math.min(2_000, clusterConnectTimeoutMs));
        config.setConnectionStrategyConfig(new ClientConnectionStrategyConfig()
                .setAsyncStart(false)
                .setConnectionRetryConfig(retry));
        return config;
    }

    private void addMapConfig(Config config, String namePattern) {
        EvictionConfig eviction = new EvictionConfig()
                .setEvictionPolicy(evictionPolicy)
                .setMaxSizePolicy(maxSizePolicy)
                .setSize(maxEntries);
        config.addMapConfig(new MapConfig(namePattern)
                .setBackupCount(backupCount)
                .setTimeToLiveSeconds(ttlSeconds)
                .setEvictionConfig(eviction));
    }

    private static void disableDiscovery(JoinConfig join) {
        join.getMulticastConfig().setEnabled(false);
        join.getTcpIpConfig().setEnabled(false).clear();
        join.getAwsConfig().setEnabled(false);
        join.getGcpConfig().setEnabled(false);
        join.getAzureConfig().setEnabled(false);
        join.getKubernetesConfig().setEnabled(false);
        join.getEurekaConfig().setEnabled(false);
        join.getAutoDetectionConfig().setEnabled(false);
        join.getDiscoveryConfig().getDiscoveryStrategyConfigs().clear();
    }

    private void bindLoopbackTestMember(NetworkConfig network) {
        for (String endpoint : endpoints) {
            Endpoint parsed = Endpoint.parse(endpoint);
            if (parsed.port == port && parsed.isLoopback()) {
                network.getInterfaces().setEnabled(true).addInterface(parsed.host);
                network.setPublicAddress(endpoint);
                return;
            }
        }
    }

    private static List<String> endpoints(Map<String, String> properties, String key) {
        String configured = trimToNull(properties.get(key));
        if (configured == null) {
            throw new CacheConfigurationException(key + " must contain at least one host:port endpoint");
        }
        Map<String, String> ordered = new LinkedHashMap<String, String>();
        for (String candidate : configured.split(",", -1)) {
            Endpoint endpoint = Endpoint.parse(candidate.trim());
            ordered.putIfAbsent(endpoint.canonical, endpoint.canonical);
        }
        if (ordered.isEmpty()) {
            throw new CacheConfigurationException(key + " must contain at least one host:port endpoint");
        }
        return Collections.unmodifiableList(new ArrayList<String>(ordered.values()));
    }

    private static int integer(Map<String, String> properties, String key, int defaultValue, int minimum, int maximum) {
        String configured = trimToNull(properties.get(key));
        if (configured == null) {
            return defaultValue;
        }
        try {
            int value = Integer.parseInt(configured);
            if (value < minimum || value > maximum) {
                throw new NumberFormatException();
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new CacheConfigurationException(key + " must be in " + minimum + ".." + maximum, ex);
        }
    }

    private static boolean bool(Map<String, String> properties, String key, boolean defaultValue) {
        String configured = trimToNull(properties.get(key));
        if (configured == null) {
            return defaultValue;
        }
        if ("true".equalsIgnoreCase(configured)) {
            return true;
        }
        if ("false".equalsIgnoreCase(configured)) {
            return false;
        }
        throw new CacheConfigurationException(key + " must be true or false");
    }

    private static <E extends Enum<E>> E enumValue(Map<String, String> properties, String key, String defaultValue,
            Class<E> enumType) {
        String configured = value(properties, key, defaultValue).toUpperCase(Locale.ROOT);
        try {
            return Enum.valueOf(enumType, configured);
        } catch (IllegalArgumentException ex) {
            throw new CacheConfigurationException("invalid value for " + key + ": " + configured, ex);
        }
    }

    private static String value(Map<String, String> properties, String key, String defaultValue) {
        String configured = trimToNull(properties.get(key));
        return configured == null ? defaultValue : configured;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static final class Endpoint {
        private final String host;
        private final int port;
        private final String canonical;

        private Endpoint(String host, int port, boolean ipv6) {
            this.host = host;
            this.port = port;
            this.canonical = (ipv6 ? "[" + host + "]" : host) + ":" + port;
        }

        private static Endpoint parse(String value) {
            Matcher matcher = HOST_PORT.matcher(value);
            boolean ipv6 = false;
            if (!matcher.matches()) {
                matcher = IPV6_PORT.matcher(value);
                ipv6 = true;
            }
            if (!matcher.matches()) {
                throw new CacheConfigurationException("invalid Hazelcast endpoint '" + value + "'; expected host:port");
            }
            int port;
            try {
                port = Integer.parseInt(matcher.group(2));
            } catch (NumberFormatException ex) {
                throw new CacheConfigurationException("invalid Hazelcast endpoint port in '" + value + "'", ex);
            }
            if (port < 1 || port > 65_535) {
                throw new CacheConfigurationException("Hazelcast endpoint port must be in 1..65535: '" + value + "'");
            }
            String host = matcher.group(1).toLowerCase(Locale.ROOT);
            validateHost(host, ipv6, value);
            return new Endpoint(host, port, ipv6);
        }

        private static void validateHost(String host, boolean ipv6, String endpoint) {
            if (ipv6) {
                try {
                    InetAddress address = InetAddress.getByName(host);
                    if (!(address instanceof Inet6Address)) {
                        throw invalidEndpoint(endpoint);
                    }
                } catch (UnknownHostException ex) {
                    throw invalidEndpoint(endpoint);
                }
                return;
            }
            if (host.length() > 253 || host.startsWith(".") || host.endsWith(".")) {
                throw invalidEndpoint(endpoint);
            }
            String[] labels = host.split("\\.", -1);
            boolean numeric = true;
            for (String label : labels) {
                if (label.isEmpty() || label.length() > 63 || !Character.isLetterOrDigit(label.charAt(0))
                        || !Character.isLetterOrDigit(label.charAt(label.length() - 1))) {
                    throw invalidEndpoint(endpoint);
                }
                for (int index = 0; index < label.length(); index++) {
                    char character = label.charAt(index);
                    if (!Character.isDigit(character)) {
                        numeric = false;
                    }
                }
            }
            if (numeric) {
                if (labels.length != 4) {
                    throw invalidEndpoint(endpoint);
                }
                for (String label : labels) {
                    try {
                        if (Integer.parseInt(label) > 255) {
                            throw invalidEndpoint(endpoint);
                        }
                    } catch (NumberFormatException ex) {
                        throw invalidEndpoint(endpoint);
                    }
                }
            }
        }

        private static CacheConfigurationException invalidEndpoint(String endpoint) {
            return new CacheConfigurationException("invalid Hazelcast endpoint '" + endpoint + "'; expected host:port");
        }

        private boolean isLoopback() {
            return "localhost".equals(host) || "127.0.0.1".equals(host) || "::1".equals(host)
                    || "0:0:0:0:0:0:0:1".equals(host);
        }
    }
}
