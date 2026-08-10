package io.github.rajatpuri.cache.provider.redis;

import java.util.List;
import java.util.Set;

interface RedisCommands {
    byte[] get(String key);

    List<byte[]> mget(List<String> keys);

    void set(String key, byte[] value, long ttlMillis);

    void delete(String key);

    Long pttl(String key);

    void addToSet(String key, String member);

    void removeFromSet(String key, String member);

    Set<String> getSetMembers(String key);

    RedisScanPage scan(String cursor, String pattern, int count);

    void unlink(List<String> keys);

    void deleteAll(List<String> keys);
}
