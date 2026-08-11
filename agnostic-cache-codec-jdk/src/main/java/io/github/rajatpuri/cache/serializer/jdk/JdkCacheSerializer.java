package io.github.rajatpuri.cache.serializer.jdk;

import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.util.Objects;

/** Payload serializer using standard Java object serialization for trusted cache data. */
public final class JdkCacheSerializer implements CacheSerializer {
    @Override
    public String id() {
        return "jdk";
    }

    @Override
    public boolean supports(Class<?> valueType) {
        return valueType != null && Serializable.class.isAssignableFrom(valueType);
    }

    @Override
    public <V> byte[] serialize(V value, Class<V> valueType) {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(valueType, "valueType");
        if (!supports(valueType)) {
            throw new CacheSerializationException("JDK serializer requires Serializable values");
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(value);
            }
            return bytes.toByteArray();
        } catch (IOException ex) {
            throw new CacheSerializationException("failed to serialize value with JDK serializer", ex);
        }
    }

    @Override
    public <V> V deserialize(byte[] payload, Class<V> valueType) {
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(valueType, "valueType");
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(payload))) {
            Object value = in.readObject();
            if (!valueType.isInstance(value)) {
                throw new CacheSerializationException("JDK payload is not assignable to " + valueType.getName());
            }
            return valueType.cast(value);
        } catch (IOException | ClassNotFoundException ex) {
            throw new CacheSerializationException("failed to deserialize JDK payload", ex);
        }
    }
}

