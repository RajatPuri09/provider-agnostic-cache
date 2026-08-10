package io.github.rajatpuri.cache.spi;

import io.github.rajatpuri.cache.CacheConfig;

import java.math.BigInteger;
import java.time.Duration;
import java.util.Objects;

public final class Ttl {
    private Ttl() {
    }

    public static Duration requireApiTtl(Duration ttl) {
        Objects.requireNonNull(ttl, "ttl");
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
        if (ttl.compareTo(CacheConfig.MAX_TTL) > 0) {
            throw new IllegalArgumentException("ttl exceeds " + CacheConfig.MAX_TTL);
        }
        millisCeiling(ttl);
        return ttl;
    }

    public static long millisCeiling(Duration ttl) {
        requireTtlRangeOnly(ttl);
        BigInteger nanos = BigInteger.valueOf(ttl.getSeconds()).multiply(BigInteger.valueOf(1_000_000_000L))
                .add(BigInteger.valueOf(ttl.getNano()));
        BigInteger[] divided = nanos.divideAndRemainder(BigInteger.valueOf(1_000_000L));
        BigInteger millis = divided[1].signum() == 0 ? divided[0] : divided[0].add(BigInteger.ONE);
        if (millis.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException("ttl overflows milliseconds");
        }
        return millis.longValue();
    }

    public static Long ttlSecondsCeiling(Long remainingMillis) {
        if (remainingMillis == null || remainingMillis <= 0L) {
            return null;
        }
        return (remainingMillis + 999L) / 1000L;
    }

    private static void requireTtlRangeOnly(Duration ttl) {
        Objects.requireNonNull(ttl, "ttl");
        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException("ttl must be positive");
        }
        if (ttl.compareTo(CacheConfig.MAX_TTL) > 0) {
            throw new IllegalArgumentException("ttl exceeds " + CacheConfig.MAX_TTL);
        }
    }
}

