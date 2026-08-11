package io.github.rajatpuri.cache.spi;

/**
 * Thread-safe serializer plugin for payload bytes.
 *
 * <p>Implementations must expose a side-effect-free public no-argument constructor. They
 * serialize only their payload format and must not add or parse the framework envelope;
 * bootstrap supplies envelope handling to providers.</p>
 */
public interface CacheSerializer {
    /** Returns the canonical lowercase ID used by {@code cache.serializer}. */
    String id();

    /** Returns whether this serializer supports the supplied top-level value class. */
    boolean supports(Class<?> valueType);

    /** Serializes a non-null value to serializer-specific payload bytes. */
    <V> byte[] serialize(V value, Class<V> valueType);

    /** Deserializes payload bytes and validates the requested top-level value class. */
    <V> V deserialize(byte[] payload, Class<V> valueType);
}

