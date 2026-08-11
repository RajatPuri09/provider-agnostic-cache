package io.github.rajatpuri.cache.testkit;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.UUID;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackagingSmokeTest {
    private static final String PROVIDER_SPI = "io.github.rajatpuri.cache.spi.CacheProvider";
    private static final String SERIALIZER_SPI = "io.github.rajatpuri.cache.spi.CacheSerializer";
    private static final String PROVIDER_SERVICE = "META-INF/services/" + PROVIDER_SPI;

    private final Path root = Paths.get(requiredProperty("pacache.test.reactorRoot"));
    private final String version = requiredProperty("pacache.test.projectVersion");

    @Test
    void modularClasspathDiscoversProvidersAndSerializerWithoutRuntimeAggregator() throws Exception {
        List<Path> classpath = withExternalDependencies(Arrays.asList(
                jar("agnostic-cache-api"),
                jar("agnostic-cache-spi"),
                jar("agnostic-cache-bootstrap"),
                jar("agnostic-cache-provider-redis"),
                jar("agnostic-cache-provider-hazelcast"),
                jar("agnostic-cache-codec-jdk")));

        assertDiscovery(classpath);
        assertFalse(classpath.contains(jar("agnostic-cache-runtime")));
    }

    @Test
    void convenienceClasspathDiscoversBothProvidersAndDefaultSerializer() throws Exception {
        List<Path> classpath = withExternalDependencies(Arrays.asList(
                jar("agnostic-cache-bundle"),
                jar("agnostic-cache-api"),
                jar("agnostic-cache-spi"),
                jar("agnostic-cache-bootstrap"),
                jar("agnostic-cache-runtime"),
                jar("agnostic-cache-provider-redis"),
                jar("agnostic-cache-provider-hazelcast"),
                jar("agnostic-cache-codec-jdk")));

        assertDiscovery(classpath);
        assertDependencyOnlyJar(jar("agnostic-cache-bundle"));
    }

    @Test
    void shadedClasspathUsesMergedServicesAndRelocatedBackendsWithoutEmbeddedApi() throws Exception {
        Path shaded = jar("agnostic-cache-runtime", "shaded");
        List<Path> classpath = Arrays.asList(
                jar("agnostic-cache-api"),
                jar("agnostic-cache-spi"),
                jar("agnostic-cache-bootstrap"),
                jar("agnostic-cache-codec-jdk"),
                externalJar("slf4j-api-"),
                shaded);

        assertDiscovery(classpath);
        assertShadedHazelcastRoundTrip(classpath);
        try (JarFile jar = new JarFile(shaded.toFile())) {
            assertNotNull(jar.getJarEntry(PROVIDER_SERVICE));
            assertEquals(new LinkedHashSet<String>(Arrays.asList(
                    "io.github.rajatpuri.cache.provider.redis.RedisCacheProvider",
                    "io.github.rajatpuri.cache.provider.hazelcast.HazelcastCacheProvider")),
                    serviceLines(jar, PROVIDER_SERVICE));
            assertNotNull(jar.getJarEntry(
                    "io/github/rajatpuri/cache/internal/shaded/hazelcast/core/Hazelcast.class"));
            assertNotNull(jar.getJarEntry(
                    "io/github/rajatpuri/cache/internal/shaded/lettuce/core/RedisClient.class"));
            assertTrue(jar.getJarEntry("com/hazelcast/core/Hazelcast.class") == null);
            assertTrue(jar.getJarEntry("io/lettuce/core/RedisClient.class") == null);
            assertTrue(jar.getJarEntry("io/github/rajatpuri/cache/Cache.class") == null);
            assertTrue(jar.getJarEntry("io/github/rajatpuri/cache/spi/CacheProvider.class") == null);
            assertNoSignatures(jar);
        }
    }

    private void assertDiscovery(List<Path> classpath) throws Exception {
        URL[] urls = new URL[classpath.size()];
        for (int index = 0; index < classpath.size(); index++) {
            Path artifact = classpath.get(index);
            assertTrue(Files.isRegularFile(artifact), "missing artifact " + artifact);
            urls[index] = artifact.toUri().toURL();
        }
        try (URLClassLoader loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
            assertEquals(new LinkedHashSet<String>(Arrays.asList("redis", "hazelcast")),
                    discoveredIds(loader, PROVIDER_SPI));
            assertEquals(Collections.singleton("jdk"), discoveredIds(loader, SERIALIZER_SPI));
        }
    }

    private List<Path> withExternalDependencies(List<Path> projectArtifacts) {
        List<Path> classpath = new ArrayList<Path>(projectArtifacts);
        String resolvedClasspath = requiredProperty("surefire.test.class.path");
        for (String element : resolvedClasspath.split(java.io.File.pathSeparator)) {
            Path dependency = Paths.get(element).toAbsolutePath().normalize();
            if (dependency.toString().endsWith(".jar") && !dependency.startsWith(root)) {
                classpath.add(dependency);
            }
        }
        return classpath;
    }

    private Path externalJar(String fileNamePrefix) {
        String resolvedClasspath = requiredProperty("surefire.test.class.path");
        List<Path> matches = new ArrayList<Path>();
        for (String element : resolvedClasspath.split(java.io.File.pathSeparator)) {
            Path dependency = Paths.get(element).toAbsolutePath().normalize();
            if (dependency.getFileName().toString().startsWith(fileNamePrefix)
                    && dependency.toString().endsWith(".jar")) {
                matches.add(dependency);
            }
        }
        if (matches.size() != 1) {
            throw new IllegalStateException("expected one external JAR starting with "
                    + fileNamePrefix + " but found " + matches);
        }
        return matches.get(0);
    }

    private static Set<String> discoveredIds(ClassLoader loader, String serviceTypeName) throws Exception {
        Class<?> serviceType = loader.loadClass(serviceTypeName);
        Method id = serviceType.getMethod("id");
        Set<String> ids = new LinkedHashSet<String>();
        for (Object service : ServiceLoader.load(serviceType, loader)) {
            ids.add((String) id.invoke(service));
        }
        return ids;
    }

    private static void assertShadedHazelcastRoundTrip(List<Path> classpath) throws Exception {
        URL[] urls = new URL[classpath.size()];
        for (int index = 0; index < classpath.size(); index++) {
            urls[index] = classpath.get(index).toUri().toURL();
        }
        ClassLoader originalContextLoader = Thread.currentThread().getContextClassLoader();
        try (URLClassLoader loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
            Thread.currentThread().setContextClassLoader(loader);
            Class<?> bootstrap = loader.loadClass("io.github.rajatpuri.cache.bootstrap.CacheBootstrap");
            Method shutdown = bootstrap.getMethod("shutdown");
            try {
                Properties properties = new Properties();
                properties.setProperty("cache.provider", "hazelcast");
                properties.setProperty("cache.serializer", "jdk");
                properties.setProperty("cache.namespace", "packaging-" + UUID.randomUUID());
                properties.setProperty("cache.failFast", "true");
                properties.setProperty("cache.hazelcast.mode", "embedded-local");
                properties.setProperty("cache.hazelcast.instanceName", "packaging-smoke-" + UUID.randomUUID());
                properties.setProperty("cache.hazelcast.port", Integer.toString(freePort()));
                properties.setProperty("cache.hazelcast.portAutoIncrement", "false");
                properties.setProperty("cache.hazelcast.backupCount", "0");

                Object manager = bootstrap.getMethod("start", Properties.class).invoke(null, properties);
                Class<?> managerType = loader.loadClass("io.github.rajatpuri.cache.CacheManager");
                Object cache = managerType.getMethod("getCache", String.class, Class.class)
                        .invoke(manager, "values", String.class);
                Class<?> cacheType = loader.loadClass("io.github.rajatpuri.cache.Cache");
                Method put = cacheType.getMethod("put", String.class, Object.class);
                Method get = cacheType.getMethod("get", String.class);
                put.invoke(cache, "answer", "packaged");
                assertEquals("packaged", get.invoke(cache, "answer"));
            } finally {
                shutdown.invoke(null);
            }
        } finally {
            Thread.currentThread().setContextClassLoader(originalContextLoader);
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static Set<String> serviceLines(JarFile jar, String name) throws IOException {
        JarEntry entry = jar.getJarEntry(name);
        Set<String> lines = new LinkedHashSet<String>();
        try (InputStream input = jar.getInputStream(entry);
                BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String value = line.trim();
                if (!value.isEmpty() && !value.startsWith("#")) {
                    lines.add(value);
                }
            }
        }
        return lines;
    }

    private static void assertDependencyOnlyJar(Path artifact) throws IOException {
        try (JarFile jar = new JarFile(artifact.toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            List<String> classes = new ArrayList<String>();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (name.endsWith(".class")) {
                    classes.add(name);
                }
            }
            assertTrue(classes.isEmpty(), "dependency-only bundle contains classes: " + classes);
        }
    }

    private static void assertNoSignatures(JarFile jar) {
        Enumeration<JarEntry> entries = jar.entries();
        while (entries.hasMoreElements()) {
            String name = entries.nextElement().getName().toUpperCase();
            assertFalse(name.startsWith("META-INF/")
                    && (name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA")),
                    "signature file was retained: " + name);
        }
    }

    private Path jar(String module) {
        return jar(module, null);
    }

    private Path jar(String module, String classifier) {
        String suffix = classifier == null ? "" : "-" + classifier;
        return root.resolve(module).resolve("target").resolve(module + "-" + version + suffix + ".jar");
    }

    private static String requiredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("missing system property " + name);
        }
        return value;
    }
}
