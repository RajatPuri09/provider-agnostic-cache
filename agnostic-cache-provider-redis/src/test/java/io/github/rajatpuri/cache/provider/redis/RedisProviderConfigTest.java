package io.github.rajatpuri.cache.provider.redis;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.spi.CacheProvider;
import org.junit.jupiter.api.Test;

import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedisProviderConfigTest {
    @Test
    void appliesDefaultsAndValidatesRanges() {
        RedisProviderConfig defaults = RedisProviderConfig.from(CacheConfig.defaults());

        assertEquals("localhost", defaults.host());
        assertEquals(6379, defaults.port());
        assertEquals(200, defaults.timeoutMs());
        assertEquals(250, defaults.scanCount());

        assertInvalid("cache.redis.port", "0");
        assertInvalid("cache.redis.port", "65536");
        assertInvalid("cache.redis.timeoutMs", "0");
        assertInvalid("cache.redis.scanCount", "10001");
        assertInvalid("cache.redis.ssl", "yes");
    }

    @Test
    void enforcesAuthenticationConfiguration() {
        CacheConfig missingPassword = CacheConfig.builder()
                .property("cache.redis.auth.enabled", "true")
                .build();
        CacheConfig misleadingPassword = CacheConfig.builder()
                .property("cache.redis.auth.password", "secret")
                .build();

        assertThrows(CacheConfigurationException.class, () -> RedisProviderConfig.from(missingPassword));
        assertThrows(CacheConfigurationException.class, () -> RedisProviderConfig.from(misleadingPassword));
    }

    @Test
    void serviceDescriptorDiscoversRedisProvider() {
        boolean discovered = false;
        for (CacheProvider provider : ServiceLoader.load(CacheProvider.class)) {
            discovered = discovered || "redis".equals(provider.id());
        }
        assertTrue(discovered);
    }

    private static void assertInvalid(String key, String value) {
        CacheConfig config = CacheConfig.builder().property(key, value).build();
        assertThrows(CacheConfigurationException.class, () -> RedisProviderConfig.from(config));
    }
}
