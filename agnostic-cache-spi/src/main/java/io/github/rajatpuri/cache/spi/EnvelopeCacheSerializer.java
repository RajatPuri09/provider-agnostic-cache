package io.github.rajatpuri.cache.spi;

import io.github.rajatpuri.cache.CacheSerializationException;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * Final framework serializer wrapper that adds and validates the PACH v1 envelope.
 */
public final class EnvelopeCacheSerializer implements CacheSerializer {
    /** Maximum serializer-specific payload size accepted by the envelope. */
    public static final int MAX_PAYLOAD_BYTES = 67_108_864;
    private static final byte[] MAGIC = new byte[] {0x50, 0x41, 0x43, 0x48};
    private static final byte VERSION = 0x01;
    private static final byte[] JAVA_STREAM_MAGIC = new byte[] {(byte) 0xAC, (byte) 0xED};

    private final CacheSerializer delegate;
    private final String serializerId;
    private final byte[] serializerIdBytes;

    /** Creates an envelope wrapper around one selected payload serializer. */
    public EnvelopeCacheSerializer(CacheSerializer delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.serializerId = PluginIds.requireAdvertisedId(delegate.id());
        this.serializerIdBytes = serializerId.getBytes(StandardCharsets.UTF_8);
        if (serializerIdBytes.length < 1 || serializerIdBytes.length > 32) {
            throw new IllegalArgumentException("serializer id must be 1..32 UTF-8 bytes");
        }
    }

    @Override
    public String id() {
        return serializerId;
    }

    @Override
    public boolean supports(Class<?> valueType) {
        return delegate.supports(valueType);
    }

    @Override
    public <V> byte[] serialize(V value, Class<V> valueType) {
        Objects.requireNonNull(valueType, "valueType");
        Objects.requireNonNull(value, "value");
        if (!valueType.isInstance(value)) {
            throw new CacheSerializationException("value is not assignable to " + valueType.getName());
        }
        if (!delegate.supports(valueType)) {
            throw new CacheSerializationException("serializer '" + serializerId + "' does not support " + valueType.getName());
        }
        byte[] payload = Objects.requireNonNull(delegate.serialize(value, valueType), "payload");
        if (payload.length > MAX_PAYLOAD_BYTES) {
            throw new CacheSerializationException("payload exceeds " + MAX_PAYLOAD_BYTES + " bytes");
        }
        ByteBuffer buffer = ByteBuffer.allocate(MAGIC.length + 1 + 1 + serializerIdBytes.length + 4 + payload.length);
        buffer.put(MAGIC);
        buffer.put(VERSION);
        buffer.put((byte) serializerIdBytes.length);
        buffer.put(serializerIdBytes);
        buffer.putInt(payload.length);
        buffer.put(payload);
        return buffer.array();
    }

    @Override
    public <V> V deserialize(byte[] bytes, Class<V> valueType) {
        Objects.requireNonNull(bytes, "bytes");
        Objects.requireNonNull(valueType, "valueType");
        byte[] payload = decodePayload(bytes);
        V value = delegate.deserialize(payload, valueType);
        if (value != null && !valueType.isInstance(value)) {
            throw new CacheSerializationException("deserialized value is not assignable to " + valueType.getName());
        }
        return value;
    }

    /** Returns whether the bytes begin with the PACH envelope magic marker. */
    public boolean isEnvelope(byte[] bytes) {
        return startsWith(bytes, MAGIC);
    }

    private byte[] decodePayload(byte[] bytes) {
        if (!startsWith(bytes, MAGIC)) {
            if ("jdk".equals(serializerId) && startsWith(bytes, JAVA_STREAM_MAGIC)) {
                return bytes;
            }
            throw new CacheSerializationException("cache value is not a PACH envelope");
        }
        int minimumHeader = MAGIC.length + 1 + 1 + 4;
        if (bytes.length < minimumHeader) {
            throw new CacheSerializationException("cache envelope is truncated");
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        byte[] magic = new byte[MAGIC.length];
        buffer.get(magic);
        byte version = buffer.get();
        if (version != VERSION) {
            throw new CacheSerializationException("unsupported cache envelope version " + (version & 0xFF));
        }
        int idLength = buffer.get() & 0xFF;
        if (idLength < 1 || idLength > 32 || buffer.remaining() < idLength + 4) {
            throw new CacheSerializationException("invalid serializer id length in cache envelope");
        }
        byte[] idBytes = new byte[idLength];
        buffer.get(idBytes);
        String envelopeSerializer = new String(idBytes, StandardCharsets.UTF_8);
        try {
            PluginIds.requireAdvertisedId(envelopeSerializer);
        } catch (IllegalArgumentException ex) {
            throw new CacheSerializationException("invalid serializer id in cache envelope", ex);
        }
        if (!serializerId.equals(envelopeSerializer)) {
            throw new CacheSerializationException("cache envelope was written by serializer '" + envelopeSerializer + "'");
        }
        int payloadLength = buffer.getInt();
        if (payloadLength < 0 || payloadLength > MAX_PAYLOAD_BYTES) {
            throw new CacheSerializationException("invalid cache envelope payload length");
        }
        if (buffer.remaining() != payloadLength) {
            throw new CacheSerializationException("cache envelope payload length mismatch");
        }
        byte[] payload = new byte[payloadLength];
        buffer.get(payload);
        return payload;
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        return bytes.length >= prefix.length && Arrays.equals(Arrays.copyOf(bytes, prefix.length), prefix);
    }
}

