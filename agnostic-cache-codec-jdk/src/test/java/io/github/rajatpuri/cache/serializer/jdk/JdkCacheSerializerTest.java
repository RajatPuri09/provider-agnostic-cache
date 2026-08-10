package io.github.rajatpuri.cache.serializer.jdk;

import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JdkCacheSerializerTest {
    @Test
    void roundTripsSerializableValuesThroughEnvelope() {
        EnvelopeCacheSerializer serializer = new EnvelopeCacheSerializer(new JdkCacheSerializer());
        User user = new User("Ada", 36);

        User decoded = serializer.deserialize(serializer.serialize(user, User.class), User.class);

        assertEquals(user, decoded);
    }

    @Test
    void rejectsNonSerializableTypes() {
        JdkCacheSerializer serializer = new JdkCacheSerializer();

        assertThrows(CacheSerializationException.class, () -> serializer.serialize(new NotSerializable("Ada"), NotSerializable.class));
    }

    @Test
    void serviceDescriptorDiscoversJdkSerializer() {
        boolean discovered = false;
        for (CacheSerializer serializer : ServiceLoader.load(CacheSerializer.class)) {
            discovered = discovered || "jdk".equals(serializer.id());
        }
        assertTrue(discovered);
    }

    private static final class User implements Serializable {
        private static final long serialVersionUID = 1L;
        private final String name;
        private final int age;

        private User(String name, int age) {
            this.name = name;
            this.age = age;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof User)) {
                return false;
            }
            User that = (User) other;
            return age == that.age && name.equals(that.name);
        }

        @Override
        public int hashCode() {
            return name.hashCode() * 31 + age;
        }
    }

    private static final class NotSerializable {
        private final String name;

        private NotSerializable(String name) {
            this.name = name;
        }
    }
}

