package io.github.rajatpuri.cache.serializer.proto;

import com.google.protobuf.MessageLite;
import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Objects;

/** Payload serializer for generated Protobuf {@link MessageLite} classes. */
public final class ProtobufCacheSerializer implements CacheSerializer {
    @Override
    public String id() {
        return "protobuf";
    }

    @Override
    public boolean supports(Class<?> valueType) {
        return valueType != null && MessageLite.class.isAssignableFrom(valueType);
    }

    @Override
    public <V> byte[] serialize(V value, Class<V> valueType) {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(valueType, "valueType");
        if (!supports(valueType)) {
            throw new CacheSerializationException("Protobuf serializer requires MessageLite values");
        }
        return ((MessageLite) value).toByteArray();
    }

    @Override
    public <V> V deserialize(byte[] payload, Class<V> valueType) {
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(valueType, "valueType");
        if (!supports(valueType)) {
            throw new CacheSerializationException("Protobuf serializer requires MessageLite values");
        }
        try {
            Method parseFrom = valueType.getMethod("parseFrom", byte[].class);
            Object value = parseFrom.invoke(null, payload);
            return valueType.cast(value);
        } catch (NoSuchMethodException | IllegalAccessException | InvocationTargetException ex) {
            throw new CacheSerializationException("failed to deserialize Protobuf payload", ex);
        }
    }
}

