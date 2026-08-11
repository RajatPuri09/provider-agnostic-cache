package io.github.rajatpuri.cache.serializer.cbor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.cbor.CBORFactory;
import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;

import java.io.IOException;
import java.util.Objects;

/** Payload serializer using a reusable, thread-safe Jackson CBOR mapper. */
public final class CborCacheSerializer implements CacheSerializer {
    private final ObjectMapper mapper = new ObjectMapper(new CBORFactory());

    @Override
    public String id() {
        return "cbor";
    }

    @Override
    public boolean supports(Class<?> valueType) {
        return valueType != null;
    }

    @Override
    public <V> byte[] serialize(V value, Class<V> valueType) {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(valueType, "valueType");
        try {
            return mapper.writeValueAsBytes(value);
        } catch (IOException ex) {
            throw new CacheSerializationException("failed to serialize value with CBOR serializer", ex);
        }
    }

    @Override
    public <V> V deserialize(byte[] payload, Class<V> valueType) {
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(valueType, "valueType");
        try {
            return mapper.readValue(payload, valueType);
        } catch (IOException ex) {
            throw new CacheSerializationException("failed to deserialize CBOR payload", ex);
        }
    }
}

