package io.github.rajatpuri.cache.spi;

/**
 * Serializer plugin for payload bytes. Implementations must not add the framework envelope themselves.
 */
public interface CacheSerializer {
    String id();

    boolean supports(Class<?> valueType);

    <V> byte[] serialize(V value, Class<V> valueType);

    <V> V deserialize(byte[] payload, Class<V> valueType);
}

