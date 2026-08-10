package io.github.rajatpuri.cache.provider.hazelcast;

import com.hazelcast.config.Config;
import com.hazelcast.config.JoinConfig;
import com.hazelcast.config.MapConfig;
import com.hazelcast.config.MaxSizePolicy;
import com.hazelcast.config.NetworkConfig;
import com.hazelcast.config.EvictionConfig;
import com.hazelcast.config.EvictionPolicy;
import com.hazelcast.core.Hazelcast;
import com.hazelcast.core.HazelcastInstance;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.spi.CacheProvider;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;

import java.util.Map;
import java.util.UUID;

public final class HazelcastCacheProvider implements CacheProvider {
    @Override
    public String id() {
        return "hazelcast";
    }

    @Override
    public CacheManager create(CacheConfig cacheConfig, CacheSerializer serializer) {
        Map<String, String> properties = cacheConfig.properties();
        String mode = properties.getOrDefault("cache.hazelcast.mode", "embedded-local").trim();
        if (!"embedded-local".equals(mode)) {
            throw new CacheConfigurationException("Hazelcast mode '" + mode + "' is not implemented in this tranche");
        }
        PhysicalNameCodec names = new PhysicalNameCodec(cacheConfig.namespace());
        Config config = embeddedLocalConfig(cacheConfig, names);
        HazelcastInstance instance = null;
        try {
            instance = Hazelcast.newHazelcastInstance(config);
            return new HazelcastCacheManager(cacheConfig, serializer, names, instance);
        } catch (RuntimeException ex) {
            if (instance != null) {
                instance.shutdown();
            }
            throw new CacheConfigurationException("failed to start Hazelcast embedded-local provider", ex);
        }
    }

    private static Config embeddedLocalConfig(CacheConfig cacheConfig, PhysicalNameCodec names) {
        Map<String, String> properties = cacheConfig.properties();
        Config config = new Config();
        config.setInstanceName(properties.getOrDefault("cache.hazelcast.instanceName", "cache-instance"));
        String clusterName = properties.get("cache.hazelcast.clusterName");
        config.setClusterName(clusterName == null || clusterName.trim().isEmpty()
                ? "pacache-" + cacheConfig.namespace() + "-" + UUID.randomUUID()
                : clusterName.trim());
        NetworkConfig network = config.getNetworkConfig();
        network.setPort(Integer.parseInt(properties.getOrDefault("cache.hazelcast.port", "5701")));
        network.setPortAutoIncrement(Boolean.parseBoolean(properties.getOrDefault("cache.hazelcast.portAutoIncrement", "true")));
        JoinConfig join = network.getJoin();
        join.getMulticastConfig().setEnabled(false);
        join.getTcpIpConfig().setEnabled(false);
        join.getAutoDetectionConfig().setEnabled(false);

        addMapConfig(config, names.hazelcastValuesWildcard(), properties);
        addMapConfig(config, names.hazelcastSetsWildcard(), properties);
        return config;
    }

    private static void addMapConfig(Config config, String namePattern, Map<String, String> properties) {
        int maxEntries = Integer.parseInt(properties.getOrDefault("cache.hazelcast.maxEntries", "10000"));
        int backupCount = Integer.parseInt(properties.getOrDefault("cache.hazelcast.backupCount", "1"));
        int ttlSeconds = Integer.parseInt(properties.getOrDefault("cache.hazelcast.ttlSeconds", "0"));
        EvictionPolicy evictionPolicy = EvictionPolicy.valueOf(properties.getOrDefault("cache.hazelcast.evictionPolicy", "LRU"));
        MaxSizePolicy maxSizePolicy = MaxSizePolicy.valueOf(properties.getOrDefault("cache.hazelcast.maxSizePolicy", "PER_NODE"));

        EvictionConfig eviction = new EvictionConfig()
                .setEvictionPolicy(evictionPolicy)
                .setMaxSizePolicy(maxSizePolicy)
                .setSize(maxEntries);
        config.addMapConfig(new MapConfig(namePattern)
                .setBackupCount(backupCount)
                .setTimeToLiveSeconds(ttlSeconds)
                .setEvictionConfig(eviction));
    }
}
