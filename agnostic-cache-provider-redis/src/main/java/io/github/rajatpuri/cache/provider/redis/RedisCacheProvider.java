package io.github.rajatpuri.cache.provider.redis;

import io.github.rajatpuri.cache.CacheConfig;
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.spi.CacheProvider;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.PhysicalNameCodec;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.api.async.RedisAsyncCommands;

import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Redis provider plugin backed by the synchronous Lettuce command API. */
public final class RedisCacheProvider implements CacheProvider {
    @Override
    public String id() {
        return "redis";
    }

    @Override
    public CacheManager create(CacheConfig cacheConfig, CacheSerializer serializer) {
        Objects.requireNonNull(cacheConfig, "cacheConfig");
        Objects.requireNonNull(serializer, "serializer");
        RedisProviderConfig redisConfig = RedisProviderConfig.from(cacheConfig);
        RedisClient client = null;
        StatefulRedisConnection<String, byte[]> connection = null;
        try {
            RedisURI uri = redisUri(redisConfig);
            Duration timeout = Duration.ofMillis(redisConfig.timeoutMs());
            client = RedisClient.create(uri);
            client.setOptions(ClientOptions.builder()
                    .autoReconnect(true)
                    .socketOptions(SocketOptions.builder().connectTimeout(timeout).build())
                    .build());

            long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(redisConfig.timeoutMs());
            RedisCodec<String, byte[]> codec = RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE);
            connection = client.connectAsync(codec, uri)
                    .get(remainingMillis(deadlineNanos), TimeUnit.MILLISECONDS);
            connection.setTimeout(timeout);
            RedisAsyncCommands<String, byte[]> async = connection.async();
            String pong = async.ping().get(remainingMillis(deadlineNanos), TimeUnit.MILLISECONDS);
            if (!"PONG".equalsIgnoreCase(pong)) {
                throw new CacheConfigurationException("Redis startup health check returned an unexpected response");
            }

            StatefulRedisConnection<String, byte[]> ownedConnection = connection;
            RedisClient ownedClient = client;
            Runnable closeResources = closeResources(ownedConnection, ownedClient, timeout);
            return new RedisCacheManager(cacheConfig, serializer, new PhysicalNameCodec(cacheConfig.namespace()),
                    new LettuceRedisCommands(connection.sync()), redisConfig.scanCount(), closeResources);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            closePartial(connection, client, Duration.ofMillis(redisConfig.timeoutMs()));
            throw new CacheConfigurationException("Redis startup was interrupted", ex);
        } catch (ExecutionException | TimeoutException | RuntimeException ex) {
            closePartial(connection, client, Duration.ofMillis(redisConfig.timeoutMs()));
            if (ex instanceof CacheConfigurationException) {
                throw (CacheConfigurationException) ex;
            }
            throw new CacheConfigurationException("failed to connect to Redis within cache.redis.timeoutMs", ex);
        }
    }

    private static RedisURI redisUri(RedisProviderConfig config) {
        RedisURI.Builder builder = RedisURI.Builder.redis(config.host(), config.port())
                .withSsl(config.ssl())
                .withTimeout(Duration.ofMillis(config.timeoutMs()));
        if (config.authEnabled()) {
            char[] password = config.password();
            try {
                if (config.username().isEmpty()) {
                    builder.withPassword(password);
                } else {
                    builder.withAuthentication(config.username(), password);
                }
            } finally {
                Arrays.fill(password, '\0');
            }
        }
        return builder.build();
    }

    private static long remainingMillis(long deadlineNanos) throws TimeoutException {
        long remainingNanos = deadlineNanos - System.nanoTime();
        if (remainingNanos <= 0L) {
            throw new TimeoutException("Redis startup timed out");
        }
        return Math.max(1L, TimeUnit.NANOSECONDS.toMillis(remainingNanos));
    }

    private static Runnable closeResources(StatefulRedisConnection<String, byte[]> connection,
                                           RedisClient client, Duration timeout) {
        AtomicBoolean closed = new AtomicBoolean();
        return () -> {
            if (closed.compareAndSet(false, true)) {
                closePartial(connection, client, timeout);
            }
        };
    }

    private static void closePartial(StatefulRedisConnection<String, byte[]> connection,
                                     RedisClient client, Duration timeout) {
        if (connection != null) {
            try {
                connection.close();
            } catch (RuntimeException ignored) {
                // Continue closing the client after a partial connection failure.
            }
        }
        if (client != null) {
            try {
                client.shutdown(Duration.ZERO, timeout);
            } catch (RuntimeException ignored) {
                // Startup and operation failures must not leak the client.
            }
        }
    }
}
