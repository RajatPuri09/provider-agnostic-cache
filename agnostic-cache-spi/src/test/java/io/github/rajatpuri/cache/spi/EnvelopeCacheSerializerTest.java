package io.github.rajatpuri.cache.spi;

import io.github.rajatpuri.cache.CacheSerializationException;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnvelopeCacheSerializerTest {
    @Test
    void writesExactVersionOneEnvelope() {
        EnvelopeCacheSerializer serializer = new EnvelopeCacheSerializer(new EchoSerializer("jdk"));

        byte[] bytes = serializer.serialize("hello", String.class);

        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        assertEquals('P', buffer.get());
        assertEquals('A', buffer.get());
        assertEquals('C', buffer.get());
        assertEquals('H', buffer.get());
        assertEquals(1, buffer.get());
        int idLength = buffer.get() & 0xFF;
        byte[] id = new byte[idLength];
        buffer.get(id);
        assertEquals("jdk", new String(id, StandardCharsets.UTF_8));
        int payloadLength = buffer.getInt();
        byte[] payload = new byte[payloadLength];
        buffer.get(payload);
        assertArrayEquals("hello".getBytes(StandardCharsets.UTF_8), payload);
        assertEquals(0, buffer.remaining());
    }

    @Test
    void readsOwnEnvelope() {
        EnvelopeCacheSerializer serializer = new EnvelopeCacheSerializer(new EchoSerializer("cbor"));

        String value = serializer.deserialize(serializer.serialize("Ada", String.class), String.class);

        assertEquals("Ada", value);
    }

    @Test
    void rejectsWrongSerializerEnvelope() {
        EnvelopeCacheSerializer writer = new EnvelopeCacheSerializer(new EchoSerializer("cbor"));
        EnvelopeCacheSerializer reader = new EnvelopeCacheSerializer(new EchoSerializer("jdk"));

        byte[] bytes = writer.serialize("Ada", String.class);

        assertThrows(CacheSerializationException.class, () -> reader.deserialize(bytes, String.class));
    }

    @Test
    void rejectsUnframedBytesExceptLegacyJdkStreamMagic() {
        EnvelopeCacheSerializer cbor = new EnvelopeCacheSerializer(new EchoSerializer("cbor"));
        EnvelopeCacheSerializer jdk = new EnvelopeCacheSerializer(new CapturingSerializer("jdk"));
        byte[] legacy = new byte[] {(byte) 0xAC, (byte) 0xED, 0x00, 0x05};

        assertThrows(CacheSerializationException.class, () -> cbor.deserialize("raw".getBytes(StandardCharsets.UTF_8), String.class));
        assertEquals("aced0005", jdk.deserialize(legacy, String.class));
    }

    @Test
    void rejectsUnsupportedVersionTrailingBytesAndOversizedPayload() {
        EnvelopeCacheSerializer serializer = new EnvelopeCacheSerializer(new EchoSerializer("jdk"));
        byte[] bytes = serializer.serialize("x", String.class);

        byte[] unsupportedVersion = bytes.clone();
        unsupportedVersion[4] = 2;
        assertThrows(CacheSerializationException.class, () -> serializer.deserialize(unsupportedVersion, String.class));

        byte[] trailing = Arrays.copyOf(bytes, bytes.length + 1);
        assertThrows(CacheSerializationException.class, () -> serializer.deserialize(trailing, String.class));

        byte[] huge = headerWithPayloadLength("jdk", EnvelopeCacheSerializer.MAX_PAYLOAD_BYTES + 1);
        assertThrows(CacheSerializationException.class, () -> serializer.deserialize(huge, String.class));
    }

    @Test
    void validatesConfiguredAndAdvertisedIds() {
        assertEquals("redis", PluginIds.canonicalConfiguredId(" Redis "));
        assertThrows(IllegalArgumentException.class, () -> PluginIds.requireAdvertisedId("JDK"));
        assertThrows(IllegalArgumentException.class, () -> new EnvelopeCacheSerializer(new EchoSerializer("bad!")));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void rejectsUnsupportedAndWrongWriteTypes() {
        EnvelopeCacheSerializer serializer = new EnvelopeCacheSerializer(new EchoSerializer("jdk"));
        CacheSerializer raw = serializer;

        assertThrows(CacheSerializationException.class, () -> serializer.serialize(1, Number.class));
        assertThrows(CacheSerializationException.class, () -> raw.serialize((Object) "x", (Class) Integer.class));
    }

    private static byte[] headerWithPayloadLength(String id, int payloadLength) {
        byte[] idBytes = id.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buffer = ByteBuffer.allocate(4 + 1 + 1 + idBytes.length + 4);
        buffer.put(new byte[] {0x50, 0x41, 0x43, 0x48});
        buffer.put((byte) 1);
        buffer.put((byte) idBytes.length);
        buffer.put(idBytes);
        buffer.putInt(payloadLength);
        return buffer.array();
    }

    private static class EchoSerializer implements CacheSerializer {
        private final String id;

        private EchoSerializer(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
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

    private static final class CapturingSerializer extends EchoSerializer {
        private CapturingSerializer(String id) {
            super(id);
        }

        @Override
        public <V> V deserialize(byte[] payload, Class<V> valueType) {
            StringBuilder builder = new StringBuilder();
            for (byte b : payload) {
                builder.append(String.format("%02x", b & 0xFF));
            }
            return valueType.cast(builder.toString());
        }
    }
}
