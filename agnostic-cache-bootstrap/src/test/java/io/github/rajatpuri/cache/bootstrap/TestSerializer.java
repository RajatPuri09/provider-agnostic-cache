package io.github.rajatpuri.cache.bootstrap;

import io.github.rajatpuri.cache.spi.CacheSerializer;

import java.nio.charset.StandardCharsets;

public final class TestSerializer implements CacheSerializer {
    @Override
    public String id() {
        return "test-serializer";
    }

    @Override
    public boolean supports(Class<?> valueType) {
        return String.class.equals(valueType);
    }

    @Override
    public <V> byte[] serialize(V value, Class<V> valueType) {
        return String.valueOf(value).getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public <V> V deserialize(byte[] payload, Class<V> valueType) {
        return valueType.cast(new String(payload, StandardCharsets.UTF_8));
    }
}

