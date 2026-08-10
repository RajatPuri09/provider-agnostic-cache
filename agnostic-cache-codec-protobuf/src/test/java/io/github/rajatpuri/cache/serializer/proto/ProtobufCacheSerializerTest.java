package io.github.rajatpuri.cache.serializer.proto;

import com.google.protobuf.StringValue;
import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Test;

import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtobufCacheSerializerTest {
    @Test
    void roundTripsGeneratedMessageThroughEnvelope() {
        EnvelopeCacheSerializer serializer = new EnvelopeCacheSerializer(new ProtobufCacheSerializer());
        StringValue value = StringValue.of("Ada");

        StringValue decoded = serializer.deserialize(serializer.serialize(value, StringValue.class), StringValue.class);

        assertEquals(value, decoded);
    }

    @Test
    void rejectsNonMessageTypes() {
        ProtobufCacheSerializer serializer = new ProtobufCacheSerializer();

        assertThrows(CacheSerializationException.class, () -> serializer.serialize("Ada", String.class));
        assertThrows(CacheSerializationException.class, () -> serializer.deserialize(new byte[] {1, 2, 3}, String.class));
    }

    @Test
    void serviceDescriptorDiscoversProtobufSerializer() {
        boolean discovered = false;
        for (CacheSerializer serializer : ServiceLoader.load(CacheSerializer.class)) {
            discovered = discovered || "protobuf".equals(serializer.id());
        }
        assertTrue(discovered);
    }
}

