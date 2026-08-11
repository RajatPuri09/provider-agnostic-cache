package io.github.rajatpuri.cache.serializer.jdk;

import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectInputFilter;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Payload serializer using standard Java object serialization for trusted cache data. */
public final class JdkCacheSerializer implements CacheSerializer {
    private static final long MAX_DEPTH = 32L;
    private static final long MAX_REFERENCES = 100_000L;
    private static final long MAX_ARRAY_LENGTH = 1_000_000L;
    private static final long MAX_STREAM_BYTES = 67_108_864L;
    private static final List<String> DENIED_CLASS_PREFIXES = Arrays.asList(
            "com.sun.org.apache.xalan.internal.xsltc.trax.TemplatesImpl",
            "java.lang.ProcessBuilder",
            "java.lang.Runtime",
            "java.lang.reflect.",
            "java.rmi.",
            "javax.management.",
            "org.apache.commons.collections.functors.",
            "org.codehaus.groovy.runtime.");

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
            in.setObjectInputFilter(JdkCacheSerializer::filter);
            Object value = in.readObject();
            if (!valueType.isInstance(value)) {
                throw new CacheSerializationException("JDK payload is not assignable to " + valueType.getName());
            }
            return valueType.cast(value);
        } catch (IOException | ClassNotFoundException ex) {
            throw new CacheSerializationException("failed to deserialize JDK payload", ex);
        }
    }

    private static ObjectInputFilter.Status filter(ObjectInputFilter.FilterInfo info) {
        if (info.depth() > MAX_DEPTH || info.references() > MAX_REFERENCES
                || info.streamBytes() > MAX_STREAM_BYTES
                || info.arrayLength() > MAX_ARRAY_LENGTH) {
            return ObjectInputFilter.Status.REJECTED;
        }
        Class<?> serialClass = info.serialClass();
        if (serialClass == null) {
            return ObjectInputFilter.Status.UNDECIDED;
        }
        if (Proxy.isProxyClass(serialClass)) {
            return ObjectInputFilter.Status.REJECTED;
        }
        while (serialClass.isArray()) {
            serialClass = serialClass.getComponentType();
        }
        if (serialClass.isPrimitive()) {
            return ObjectInputFilter.Status.ALLOWED;
        }
        String className = serialClass.getName();
        for (String deniedPrefix : DENIED_CLASS_PREFIXES) {
            if (className.startsWith(deniedPrefix)) {
                return ObjectInputFilter.Status.REJECTED;
            }
        }
        return ObjectInputFilter.Status.UNDECIDED;
    }
}

