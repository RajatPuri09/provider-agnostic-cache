package io.github.rajatpuri.cache.serializer.jdk;

import io.github.rajatpuri.cache.CacheSerializationException;
import io.github.rajatpuri.cache.spi.CacheSerializer;
import io.github.rajatpuri.cache.spi.EnvelopeCacheSerializer;
import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ServiceLoader;

import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void reportsSupportedTopLevelTypesAndRejectsMalformedPayloads() {
        JdkCacheSerializer serializer = new JdkCacheSerializer();

        assertTrue(serializer.supports(String.class));
        assertTrue(serializer.supports(int[].class));
        assertFalse(serializer.supports(Object.class));
        assertFalse(serializer.supports(null));
        assertThrows(CacheSerializationException.class,
                () -> serializer.deserialize(new byte[] {1, 2, 3}, String.class));
    }

    @Test
    void rejectsPayloadWhoseValueDoesNotMatchRequestedType() {
        JdkCacheSerializer serializer = new JdkCacheSerializer();
        byte[] payload = serializer.serialize("value", String.class);

        assertThrows(CacheSerializationException.class,
                () -> serializer.deserialize(payload, Integer.class));
    }

    @Test
    void inputFilterRejectsProxyClasses() {
        JdkCacheSerializer serializer = new JdkCacheSerializer();
        SerializableRunnable proxy = (SerializableRunnable) Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {SerializableRunnable.class},
                new SerializableHandler());
        byte[] payload = serializer.serialize(proxy, SerializableRunnable.class);

        assertThrows(CacheSerializationException.class,
                () -> serializer.deserialize(payload, SerializableRunnable.class));
    }

    @Test
    void inputFilterRejectsOversizedArraysAndDeepGraphs() {
        JdkCacheSerializer serializer = new JdkCacheSerializer();
        int[] oversized = new int[1_000_001];
        byte[] arrayPayload = serializer.serialize(oversized, int[].class);
        Node root = new Node();
        Node cursor = root;
        for (int depth = 0; depth < 35; depth++) {
            cursor.next = new Node();
            cursor = cursor.next;
        }
        byte[] graphPayload = serializer.serialize(root, Node.class);

        assertThrows(CacheSerializationException.class,
                () -> serializer.deserialize(arrayPayload, int[].class));
        assertThrows(CacheSerializationException.class,
                () -> serializer.deserialize(graphPayload, Node.class));
    }

    private interface SerializableRunnable extends Runnable, Serializable {
    }

    private static final class SerializableHandler implements InvocationHandler, Serializable {
        private static final long serialVersionUID = 1L;

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {
            return null;
        }
    }

    private static final class Node implements Serializable {
        private static final long serialVersionUID = 1L;
        private Node next;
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

