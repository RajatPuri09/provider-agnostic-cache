package io.github.rajatpuri.cache.provider.hazelcast;

import com.hazelcast.client.config.ClientConfig;
import com.hazelcast.config.Config;
import com.hazelcast.config.EvictionPolicy;
import com.hazelcast.config.JoinConfig;
import com.hazelcast.config.MapConfig;
import com.hazelcast.config.MaxSizePolicy;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HazelcastProviderConfigTest {
    @Test
    void embeddedLocalUsesUniqueClusterAndDisablesDiscovery() {
        HazelcastProviderConfig parsed = HazelcastProviderConfig.parse(config());

        Config member = parsed.memberConfig(new PhysicalNameCodec("tenant"));
        JoinConfig join = member.getNetworkConfig().getJoin();

        assertEquals(HazelcastProviderConfig.Mode.EMBEDDED_LOCAL, parsed.mode());
        assertTrue(member.getClusterName().startsWith("pacache-tenant-"));
        assertDiscoveryDisabled(join);
        assertFalse(join.getTcpIpConfig().isEnabled());
        assertTrue(member.getMapConfigs().containsKey("pacache:v1:dGVuYW50:*:values"));
        assertTrue(member.getMapConfigs().containsKey("pacache:v1:dGVuYW50:*:sets"));
    }

    @Test
    void memberTcpDeduplicatesEndpointsAndBindsExplicitLoopbackMember() {
        CacheConfig config = configBuilder()
                .property("cache.hazelcast.mode", "member-tcp")
                .property("cache.hazelcast.clusterName", "cluster-a")
                .property("cache.hazelcast.port", "5711")
                .property("cache.hazelcast.portAutoIncrement", "false")
                .property("cache.hazelcast.connectionTimeoutMs", "1501")
                .property("cache.hazelcast.members", "127.0.0.1:5711,LOCALHOST:5712,127.0.0.1:5711")
                .property("cache.hazelcast.backupCount", "2")
                .property("cache.hazelcast.maxEntries", "123")
                .property("cache.hazelcast.ttlSeconds", "17")
                .property("cache.hazelcast.evictionPolicy", "LFU")
                .property("cache.hazelcast.maxSizePolicy", "PER_PARTITION")
                .build();

        HazelcastProviderConfig parsed = HazelcastProviderConfig.parse(config);
        Config member = parsed.memberConfig(new PhysicalNameCodec("tenant"));

        assertEquals(Arrays.asList("127.0.0.1:5711", "localhost:5712"), parsed.endpoints());
        assertTrue(member.getNetworkConfig().getJoin().getTcpIpConfig().isEnabled());
        assertEquals(2, member.getNetworkConfig().getJoin().getTcpIpConfig().getConnectionTimeoutSeconds());
        assertEquals("127.0.0.1:5711", member.getNetworkConfig().getPublicAddress());
        assertEquals(Arrays.asList("127.0.0.1"),
                Arrays.asList(member.getNetworkConfig().getInterfaces().getInterfaces().toArray(new String[0])));
        assertDiscoveryDisabled(member.getNetworkConfig().getJoin());
        MapConfig values = member.getMapConfigs().get("pacache:v1:dGVuYW50:*:values");
        assertEquals(2, values.getBackupCount());
        assertEquals(17, values.getTimeToLiveSeconds());
        assertEquals(123, values.getEvictionConfig().getSize());
        assertEquals(EvictionPolicy.LFU, values.getEvictionConfig().getEvictionPolicy());
        assertEquals(MaxSizePolicy.PER_PARTITION, values.getEvictionConfig().getMaxSizePolicy());
    }

    @Test
    void clientTcpConfiguresAddressesAndBoundedConnectionStrategy() {
        CacheConfig config = configBuilder()
                .property("cache.hazelcast.mode", "client-tcp")
                .property("cache.hazelcast.clusterName", "cluster-a")
                .property("cache.hazelcast.addresses", "localhost:5701,[::1]:5702")
                .property("cache.hazelcast.connectionTimeoutMs", "750")
                .property("cache.hazelcast.clusterConnectTimeoutMs", "1750")
                .build();

        HazelcastProviderConfig parsed = HazelcastProviderConfig.parse(config);
        ClientConfig client = parsed.clientConfig();

        assertEquals(Arrays.asList("localhost:5701", "[::1]:5702"), client.getNetworkConfig().getAddresses());
        assertEquals(750, client.getNetworkConfig().getConnectionTimeout());
        assertEquals(1750L, client.getConnectionStrategyConfig().getConnectionRetryConfig()
                .getClusterConnectTimeoutMillis());
        assertFalse(client.getConnectionStrategyConfig().isAsyncStart());
        assertFalse(client.getNetworkConfig().isAutoDetectionEnabled());
        assertFalse(client.getNetworkConfig().getAwsConfig().isEnabled());
        assertFalse(client.getNetworkConfig().getGcpConfig().isEnabled());
        assertFalse(client.getNetworkConfig().getAzureConfig().isEnabled());
        assertFalse(client.getNetworkConfig().getKubernetesConfig().isEnabled());
        assertFalse(client.getNetworkConfig().getEurekaConfig().isEnabled());
        assertFalse(client.getNetworkConfig().getCloudConfig().isEnabled());
        assertTrue(client.getNetworkConfig().getDiscoveryConfig().getDiscoveryStrategyConfigs().isEmpty());
    }

    @Test
    void rejectsUnknownModesMissingEndpointsAndMalformedValues() {
        assertInvalid("cache.hazelcast.mode", "multicast");
        assertInvalid("cache.hazelcast.port", "0");
        assertInvalid("cache.hazelcast.port", "65536");
        assertInvalid("cache.hazelcast.portAutoIncrement", "sometimes");
        assertInvalid("cache.hazelcast.connectionTimeoutMs", "0");
        assertInvalid("cache.hazelcast.clusterConnectTimeoutMs", "300001");
        assertInvalid("cache.hazelcast.backupCount", "7");
        assertInvalid("cache.hazelcast.maxEntries", "0");
        assertInvalid("cache.hazelcast.ttlSeconds", "-1");
        assertInvalid("cache.hazelcast.evictionPolicy", "mystery");
        assertInvalid("cache.hazelcast.maxSizePolicy", "unknown");

        assertThrows(CacheConfigurationException.class, () -> HazelcastProviderConfig.parse(configBuilder()
                .property("cache.hazelcast.mode", "member-tcp")
                .build()));
        assertThrows(CacheConfigurationException.class, () -> HazelcastProviderConfig.parse(configBuilder()
                .property("cache.hazelcast.mode", "client-tcp")
                .property("cache.hazelcast.addresses", "localhost,localhost:0")
                .build()));
        assertThrows(CacheConfigurationException.class, () -> HazelcastProviderConfig.parse(configBuilder()
                .property("cache.hazelcast.mode", "client-tcp")
                .property("cache.hazelcast.addresses", "bad_host:5701")
                .build()));
        assertThrows(CacheConfigurationException.class, () -> HazelcastProviderConfig.parse(configBuilder()
                .property("cache.hazelcast.mode", "client-tcp")
                .property("cache.hazelcast.addresses", "999.1.1.1:5701")
                .build()));
        assertThrows(CacheConfigurationException.class, () -> HazelcastProviderConfig.parse(configBuilder()
                .property("cache.hazelcast.mode", "client-tcp")
                .property("cache.hazelcast.addresses", "localhost:5701")
                .property("cache.hazelcast.connectionTimeoutMs", "2000")
                .property("cache.hazelcast.clusterConnectTimeoutMs", "1000")
                .build()));
    }

    private static void assertDiscoveryDisabled(JoinConfig join) {
        assertFalse(join.getMulticastConfig().isEnabled());
        assertFalse(join.getAwsConfig().isEnabled());
        assertFalse(join.getGcpConfig().isEnabled());
        assertFalse(join.getAzureConfig().isEnabled());
        assertFalse(join.getKubernetesConfig().isEnabled());
        assertFalse(join.getEurekaConfig().isEnabled());
        assertFalse(join.isAutoDetectionEnabled());
        assertTrue(join.getDiscoveryConfig().getDiscoveryStrategyConfigs().isEmpty());
    }

    private static void assertInvalid(String key, String value) {
        assertThrows(CacheConfigurationException.class,
                () -> HazelcastProviderConfig.parse(configBuilder().property(key, value).build()));
    }

    private static CacheConfig config() {
        return configBuilder().build();
    }

    private static CacheConfig.Builder configBuilder() {
        return CacheConfig.builder()
                .namespace("tenant")
                .provider("hazelcast")
                .serializer("string");
    }
}
