package io.github.rajatpuri.cache.testkit;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.serializer.jdk.JdkCacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.fail;

class RedisProviderContractIT {
    @Test
    void redisSatisfiesStatefulContract() {
        requireDocker();
        try (GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7.2-alpine"))
                .withExposedPorts(6379)) {
            redis.start();
            CacheConfig config = CacheConfig.builder()
                    .provider("redis")
                    .serializer("jdk")
                    .namespace("contract-" + UUID.randomUUID())
                    .property("cache.redis.host", redis.getHost())
                    .property("cache.redis.port", Integer.toString(redis.getMappedPort(6379)))
                    .property("cache.redis.timeoutMs", "2000")
                    .build();
            CacheManager manager = ProviderContractTest.provider("redis").create(
                    config, new EnvelopeCacheSerializer(new JdkCacheSerializer()));
            try {
                ProviderContract.verifyStateful(manager);
            } finally {
                manager.close();
            }
        }
    }

    private static void requireDocker() {
        boolean available;
        String reason = "Testcontainers could not discover a Docker environment";
        try {
            available = DockerClientFactory.instance().isDockerAvailable();
        } catch (RuntimeException ex) {
            available = false;
            reason = ex.toString();
        }
        if (!available && "true".equalsIgnoreCase(System.getenv("CI"))) {
            fail("Docker is required for -Pintegration in CI: " + reason);
        }
        Assumptions.assumeTrue(available, "Skipping Redis provider contract: " + reason);
    }
}
