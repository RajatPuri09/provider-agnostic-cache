package io.github.rajatpuri.cache.provider.hazelcast;

import com.hazelcast.client.HazelcastClient;
import com.hazelcast.core.Hazelcast;
import com.hazelcast.core.HazelcastInstance;
import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.spi.CacheProvider;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;

/** Hazelcast provider plugin supporting embedded member, TCP member, and TCP client modes. */
public final class HazelcastCacheProvider implements CacheProvider {
    @Override
    public String id() {
        return "hazelcast";
    }

    @Override
    public CacheManager create(CacheConfig cacheConfig, CacheSerializer serializer) {
        HazelcastProviderConfig providerConfig = HazelcastProviderConfig.parse(cacheConfig);
        PhysicalNameCodec names = new PhysicalNameCodec(cacheConfig.namespace());
        HazelcastInstance instance = null;
        try {
            instance = providerConfig.mode() == HazelcastProviderConfig.Mode.CLIENT_TCP
                    ? HazelcastClient.newHazelcastClient(providerConfig.clientConfig())
                    : Hazelcast.newHazelcastInstance(providerConfig.memberConfig(names));
            return new HazelcastCacheManager(cacheConfig, serializer, names, instance);
        } catch (RuntimeException ex) {
            if (instance != null) {
                instance.shutdown();
            }
            throw new CacheConfigurationException("failed to start Hazelcast "
                    + providerConfig.mode().id() + " provider", ex);
        }
    }
}
