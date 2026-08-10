package io.github.rajatpuri.cache.provider.redis;

import io.lettuce.core.KeyScanCursor;
import io.lettuce.core.KeyValue;
import io.lettuce.core.RedisCommandExecutionException;
import io.lettuce.core.ScanArgs;
import io.lettuce.core.ScanCursor;
import io.lettuce.core.SetArgs;
import io.lettuce.core.api.sync.RedisCommands;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class LettuceRedisCommands implements io.github.rajatpuri.cache.provider.redis.RedisCommands {
    private final RedisCommands<String, byte[]> commands;

    LettuceRedisCommands(RedisCommands<String, byte[]> commands) {
        this.commands = commands;
    }

    @Override
    public byte[] get(String key) {
        return commands.get(key);
    }

    @Override
    public List<byte[]> mget(List<String> keys) {
        List<KeyValue<String, byte[]>> values = commands.mget(keys.toArray(new String[0]));
        List<byte[]> result = new ArrayList<byte[]>(values.size());
        for (KeyValue<String, byte[]> value : values) {
            result.add(value.hasValue() ? value.getValue() : null);
        }
        return result;
    }

    @Override
    public void set(String key, byte[] value, long ttlMillis) {
        commands.set(key, value, SetArgs.Builder.px(ttlMillis));
    }

    @Override
    public void delete(String key) {
        commands.del(key);
    }

    @Override
    public Long pttl(String key) {
        return commands.pttl(key);
    }

    @Override
    public void addToSet(String key, String member) {
        commands.sadd(key, member.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void removeFromSet(String key, String member) {
        commands.srem(key, member.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Set<String> getSetMembers(String key) {
        Set<String> result = new HashSet<String>();
        for (byte[] member : commands.smembers(key)) {
            result.add(new String(member, StandardCharsets.UTF_8));
        }
        return result;
    }

    @Override
    public RedisScanPage scan(String cursor, String pattern, int count) {
        KeyScanCursor<String> page = commands.scan(ScanCursor.of(cursor),
                ScanArgs.Builder.matches(pattern).limit(count));
        return new RedisScanPage(page.getCursor(), page.isFinished(), new ArrayList<String>(page.getKeys()));
    }

    @Override
    public void unlink(List<String> keys) {
        try {
            commands.unlink(keys.toArray(new String[0]));
        } catch (RedisCommandExecutionException ex) {
            String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase(Locale.ROOT);
            if (message.contains("unknown command") && message.contains("unlink")) {
                throw new UnsupportedOperationException("UNLINK is unsupported", ex);
            }
            throw ex;
        }
    }

    @Override
    public void deleteAll(List<String> keys) {
        commands.del(keys.toArray(new String[0]));
    }
}
