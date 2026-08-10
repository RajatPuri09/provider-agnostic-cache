package io.github.rajatpuri.cache.serializer.cbor;

import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CborCacheSerializerTest {
    @Test
    void roundTripsConcreteDtoThroughEnvelope() {
        EnvelopeCacheSerializer serializer = new EnvelopeCacheSerializer(new CborCacheSerializer());
        User user = new User("Ada", Arrays.asList("admin", "eu"));

        User decoded = serializer.deserialize(serializer.serialize(user, User.class), User.class);

        assertEquals(user, decoded);
    }

    @Test
    void corruptPayloadThrowsSerializationException() {
        CborCacheSerializer serializer = new CborCacheSerializer();

        assertThrows(CacheSerializationException.class, () -> serializer.deserialize(new byte[] {1, 2, 3}, User.class));
    }

    @Test
    void serviceDescriptorDiscoversCborSerializer() {
        boolean discovered = false;
        for (CacheSerializer serializer : ServiceLoader.load(CacheSerializer.class)) {
            discovered = discovered || "cbor".equals(serializer.id());
        }
        assertTrue(discovered);
    }

    public static final class User {
        public String name;
        public List<String> roles;

        public User() {
        }

        User(String name, List<String> roles) {
            this.name = name;
            this.roles = roles;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof User)) {
                return false;
            }
            User that = (User) other;
            return Objects.equals(name, that.name) && Objects.equals(roles, that.roles);
        }

        @Override
        public int hashCode() {
            return Objects.hash(name, roles);
        }
    }
}

