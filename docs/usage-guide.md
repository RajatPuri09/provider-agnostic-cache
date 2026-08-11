# Using PACH In An Application

This guide is for application developers who want to use PACH as a synchronous cache abstraction without coupling application code to Redis or Hazelcast APIs.

PACH currently builds as `1.0-SNAPSHOT` and is not published to Maven Central. Build and install it locally before adding it to an application.

## Requirements

- Java 11 or newer.
- Maven 3.9 or newer, or the Maven Wrapper included with PACH.
- Redis only when using the Redis provider.
- No external service for Hazelcast `embedded-local` or the no-op provider.

## 1. Install PACH Locally

From the PACH repository root, run:

```sh
mvn -ntp clean install
```

Using the included wrapper:

```powershell
.\mvnw.cmd -ntp clean install
```

```sh
./mvnw -ntp clean install
```

This compiles and tests the reactor, creates the module JARs, and installs them in the local Maven repository under `io.github.rajatpuri`.

PACH is a multi-module library. There is no single standalone JAR containing the API, bootstrap, providers, serializer, and every third-party dependency. The `agnostic-cache-bundle` artifact is a dependency carrier: Maven reads its POM and resolves the required JARs. Copying only `agnostic-cache-bundle-1.0-SNAPSHOT.jar` into an application will not work.

## 2. Add PACH To The Application

For a Maven application, add the convenience dependency:

```xml
<dependency>
  <groupId>io.github.rajatpuri</groupId>
  <artifactId>agnostic-cache-bundle</artifactId>
  <version>1.0-SNAPSHOT</version>
</dependency>
```

This supplies:

- The typed cache API.
- Bootstrap and configuration loading.
- Redis and Hazelcast providers.
- The JDK serializer.

The application should normally provide an SLF4J implementation such as Logback or `slf4j-simple`. PACH depends only on the SLF4J API and does not select an application logging backend.

### Literal JAR Classpath Use

For an application that does not use Maven dependency resolution, collect the complete runtime classpath after installing PACH:

```sh
mvn -ntp -pl agnostic-cache-bundle dependency:copy-dependencies \
  -DincludeScope=runtime \
  -DoutputDirectory=/absolute/path/to/application/pach-lib
```

On PowerShell, quote dotted system properties when necessary:

```powershell
.\mvnw.cmd -ntp -pl agnostic-cache-bundle dependency:copy-dependencies `
  "-DincludeScope=runtime" `
  "-DoutputDirectory=C:\path\to\application\pach-lib"
```

Replace the example destination with the real application directory. Add every JAR in `pach-lib` to the application's compile and runtime classpath. From the application root, for example:

```sh
javac -cp "pach-lib/*" -d out src/com/example/Application.java
java -cp "out:pach-lib/*" com.example.Application
```

On Windows, use `;` instead of `:` between classpath entries:

```powershell
javac -cp "pach-lib/*" -d out src\com\example\Application.java
java -cp "out;pach-lib/*" com.example.Application
```

Do not mix shaded and unshaded provider JARs on the same classpath.

## 3. Import The Public API

Most applications need these imports:

```java
import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.bootstrap.CacheBootstrap;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.Set;
```

Applications should use only the public packages under `io.github.rajatpuri.cache`. Do not import Redis, Hazelcast, Lettuce, or internal shaded classes.

### Public Method Reference

| Method | Result |
| --- | --- |
| `CacheBootstrap.start()` | Starts PACH from defaults and external configuration sources. |
| `CacheBootstrap.start(Properties)` | Starts PACH with caller-supplied properties included. |
| `CacheBootstrap.shutdown()` | Idempotently closes provider resources and permits a later restart. |
| `CacheManager.getCache(String, Class<V>)` | Returns a typed handle for one logical cache. |
| `CacheManager.isClosed()` | Reports whether the manager has released its resources. |
| `CacheManager.close()` | Closes that manager; bootstrap users should normally call `CacheBootstrap.shutdown()`. |
| `Cache.get(String)` | Returns one value or `null` for a miss. |
| `Cache.getAll(Collection<String>)` | Returns an aligned, unmodifiable value list. |
| `Cache.put(String, V)` | Stores a value with the configured cache TTL. |
| `Cache.put(String, V, Duration)` | Stores a value with an entry-specific TTL. |
| `Cache.delete(String)` | Deletes one value entry. |
| `Cache.clear()` | Clears values and sets in this logical cache only. |
| `Cache.ttlInSeconds(String)` | Returns rounded-up remaining seconds or `null`. |
| `Cache.addToSet(String, String)` | Adds a member to a string set. |
| `Cache.removeFromSet(String, String)` | Removes a member from a string set. |
| `Cache.getSetMembers(String)` | Returns an unmodifiable set snapshot. |

## 4. Select And Configure A Provider

Provider selection is configuration-only. Application cache code remains unchanged.

### Hazelcast Embedded Local

This is the easiest setup for local development because it starts an isolated Hazelcast member inside the application process:

```java
Properties properties = new Properties();
properties.setProperty("cache.provider", "hazelcast");
properties.setProperty("cache.serializer", "jdk");
properties.setProperty("cache.namespace", "orders-service");
properties.setProperty("cache.hazelcast.mode", "embedded-local");
properties.setProperty("cache.hazelcast.instanceName", "orders-cache");
```

`embedded-local` instances do not discover or share data with other application processes.

For shared Hazelcast deployments, see the [Hazelcast topology guide](hazelcast.md) for `member-tcp` and `client-tcp` configuration.

### Redis

Start Redis separately, then configure its endpoint:

```java
Properties properties = new Properties();
properties.setProperty("cache.provider", "redis");
properties.setProperty("cache.serializer", "jdk");
properties.setProperty("cache.namespace", "orders-service");
properties.setProperty("cache.redis.host", "localhost");
properties.setProperty("cache.redis.port", "6379");
properties.setProperty("cache.redis.timeoutMs", "500");
```

For authenticated Redis, prefer environment variables or a protected external properties file rather than source code or command-line JVM properties:

```text
CACHE_REDIS_AUTH_ENABLED=true
CACHE_REDIS_AUTH_USERNAME=application
CACHE_REDIS_AUTH_PASSWORD=replace-with-secret
```

A blank username selects password-only authentication. Set `cache.redis.ssl=true` when connecting through TLS.
PACH uses normal certificate and hostname verification and does not provide a trust-all mode. Restrict access to the environment or configuration file containing credentials.

### No-Op Provider

The no-op provider validates API calls but never stores data:

```java
properties.setProperty("cache.provider", "noop");
```

It is useful when caching must be disabled without changing application code. `cache.enabled=false` also selects no-op behavior without loading provider or serializer plugins.

## 5. Start PACH And Obtain A Typed Cache

Start PACH once for the application classloader, then obtain a typed logical cache:

```java
CacheManager manager = CacheBootstrap.start(properties);
Cache<OrderStatus> orders = manager.getCache("orders", OrderStatus.class);
```

Repeated `start` calls reuse the active manager only when the complete effective configuration is identical. Starting again with different settings throws `IllegalStateException`; call `CacheBootstrap.shutdown()` before intentionally restarting with new configuration.

The first `getCache` call registers the logical name with its top-level Java type. The following is invalid and throws `IllegalStateException`:

```java
manager.getCache("orders", OrderStatus.class);
manager.getCache("orders", String.class); // Same name, conflicting type.
```

Use different logical names when storing different top-level types.

## 6. Store And Read Values

Assume `OrderStatus` is serializable when using the JDK serializer:

```java
import java.io.Serializable;

public final class OrderStatus implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String state;

    public OrderStatus(String state) {
        this.state = state;
    }

    public String getState() {
        return state;
    }
}
```

Store with the configured default TTL:

```java
orders.put("order-1007", new OrderStatus("READY"));
```

Store with an entry-specific TTL:

```java
orders.put("order-1008", new OrderStatus("PROCESSING"), Duration.ofMinutes(10));
```

Read one value:

```java
OrderStatus status = orders.get("order-1007");
if (status == null) {
    // Cache miss: load from the system of record and optionally repopulate the cache.
}
```

`get` returns `null` for a missing or expired key. PACH does not invoke a cache loader automatically.

### Cache-Aside Example

```java
OrderStatus status = orders.get(orderId);
if (status == null) {
    status = orderRepository.findStatus(orderId);
    if (status != null) {
        orders.put(orderId, status, Duration.ofMinutes(10));
    }
}
return status;
```

The application remains responsible for loading authoritative data and deciding when to invalidate or refresh entries.

## 7. Batch Reads

`getAll` returns one element for every input key. It preserves input order, preserves duplicates, and inserts `null` for misses:

```java
List<String> keys = Arrays.asList("order-1007", "missing", "order-1007");
List<OrderStatus> values = orders.getAll(keys);

// values.get(0): cached order-1007
// values.get(1): null
// values.get(2): cached order-1007 again
```

The returned list is unmodifiable.

## 8. Expiry And Invalidation

Inspect the remaining TTL:

```java
Long seconds = orders.ttlInSeconds("order-1007");
```

The result is rounded up to whole seconds. It is `null` when the key is missing, expired, or has no observable TTL.

Delete one value:

```java
orders.delete("order-1007");
```

Clear one logical cache:

```java
orders.clear();
```

`clear()` removes values and sets belonging to the current namespace and logical cache only. It does not clear another logical cache or namespace.

## 9. String Sets

Each typed cache also provides string-set operations. Sets are stored separately from typed values:

```java
orders.addToSet("priority-orders", "order-1007");
orders.addToSet("priority-orders", "order-1008");

Set<String> members = orders.getSetMembers("priority-orders");

orders.removeFromSet("priority-orders", "order-1007");
```

`getSetMembers` returns an unmodifiable snapshot. A missing set produces an empty set. PACH set methods do not accept an entry-specific TTL; a backend-level map policy may still expire set storage.

## 10. Configure TTLs

The default TTL is five minutes. Override it globally:

```java
properties.setProperty("cache.default.ttl", "15m");
```

Override it for one logical cache:

```java
properties.setProperty("cache.ttl.orders", "10m");
properties.setProperty("cache.ttl.customers", "30m");
```

Supported formats include:

- ISO-8601: `PT30S`, `PT10M`, `PT2H`.
- Milliseconds: `500ms`.
- Seconds: `30s` or `30`.
- Minutes: `10m`.
- Hours: `2h`.

Every public TTL must be positive and no greater than 100 years.

## 11. Choose Failure Behavior

PACH supports two failure policies.

Best-effort mode is the default:

```java
properties.setProperty("cache.failFast", "false");
properties.setProperty("cache.logFailures", "true");
```

In best-effort mode, provider startup failure falls back to no-op caching and recoverable backend failures behave like misses or ignored writes. This keeps cache availability from becoming application availability.

Use fail-fast mode when starting without the configured backend would make the application incorrect. In best-effort mode, ensure warning logs are collected because the public API intentionally does not expose backend-native health or connection objects.

Fail-fast mode propagates failures:

```java
properties.setProperty("cache.failFast", "true");
```

Relevant exception types are:

```java
import io.github.rajatpuri.cache.CacheConfigurationException;
import io.github.rajatpuri.cache.CacheOperationException;
import io.github.rajatpuri.cache.CacheSerializationException;
```

- `CacheConfigurationException`: invalid configuration or provider startup failure.
- `CacheOperationException`: backend operation failure.
- `CacheSerializationException`: incompatible, malformed, or unsupported serialized data.
- `IllegalArgumentException`: invalid keys, names, values, members, or TTLs.
- `IllegalStateException`: type registration conflict or use after shutdown.

Validation and unsupported-type errors throw even in best-effort mode.

## 12. Shut Down Cleanly

PACH owns Redis connections and Hazelcast members or clients created during bootstrap. Release them when the application stops:

```java
try {
    CacheManager manager = CacheBootstrap.start(properties);
    Cache<OrderStatus> orders = manager.getCache("orders", OrderStatus.class);
    // Run application work.
} finally {
    CacheBootstrap.shutdown();
}
```

For a long-running application, register shutdown with the application's lifecycle mechanism. A plain Java shutdown hook is sufficient when no framework lifecycle is available:

```java
CacheManager manager = CacheBootstrap.start(properties);
Runtime.getRuntime().addShutdownHook(new Thread(CacheBootstrap::shutdown));
```

`CacheBootstrap.shutdown()` is idempotent. Cache handles reject operations after shutdown. Do not close the bootstrap-managed manager directly and then continue using `CacheBootstrap`; use `CacheBootstrap.shutdown()`.

## Complete Embedded Example

```java
package com.example;

import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.bootstrap.CacheBootstrap;

import java.time.Duration;
import java.util.Properties;

public final class Application {
    private Application() {
    }

    public static void main(String[] args) {
        Properties properties = new Properties();
        properties.setProperty("cache.provider", "hazelcast");
        properties.setProperty("cache.serializer", "jdk");
        properties.setProperty("cache.namespace", "example-application");
        properties.setProperty("cache.hazelcast.mode", "embedded-local");
        properties.setProperty("cache.failFast", "true");

        try {
            CacheManager manager = CacheBootstrap.start(properties);
            Cache<String> messages = manager.getCache("messages", String.class);

            messages.put("welcome", "PACH is running", Duration.ofMinutes(5));
            System.out.println(messages.get("welcome"));
            System.out.println("TTL: " + messages.ttlInSeconds("welcome") + " seconds");
        } finally {
            CacheBootstrap.shutdown();
        }
    }
}
```

## Configuration Without Java Code

The same properties may be placed in an application's classpath `application.properties`:

```properties
cache.provider=redis
cache.serializer=jdk
cache.namespace=orders-service
cache.default.ttl=10m
cache.failFast=true
cache.redis.host=localhost
cache.redis.port=6379
cache.redis.timeoutMs=500
```

Then start with no explicit properties:

```java
CacheManager manager = CacheBootstrap.start();
```

Configuration precedence from lowest to highest is:

1. PACH defaults.
2. Classpath `application.properties` resources.
3. The file selected by JVM property `cache.config.file`.
4. Properties passed to `CacheBootstrap.start(Properties)`.
5. Supported environment variables.
6. JVM `cache.*` system properties.

For example:

```sh
java -Dcache.provider=redis \
     -Dcache.redis.host=cache.internal \
     -cp "app.jar:pach-lib/*" \
     com.example.Application
```

Environment and JVM system properties override values supplied in Java code. Unknown PACH and built-in provider properties fail validation, which helps catch misspellings.

An explicit external configuration file can be selected without putting its contents on the command line:

```sh
java -Dcache.config.file=/etc/my-application/pach.properties \
     -cp "app.jar:pach-lib/*" \
     com.example.Application
```

Protect that file with operating-system permissions when it contains credentials. The JVM argument contains only the file path, not the secret value.

## Serializer Options

The convenience dependency includes the JDK serializer. The top-level value type must implement `Serializable`. Use it only when cache bytes are controlled by the application; prefer CBOR or Protobuf for schema-oriented data and less trusted storage boundaries.

To use CBOR, add its locally installed artifact:

```xml
<dependency>
  <groupId>io.github.rajatpuri</groupId>
  <artifactId>agnostic-cache-codec-cbor</artifactId>
  <version>1.0-SNAPSHOT</version>
</dependency>
```

```java
properties.setProperty("cache.serializer", "cbor");
```

CBOR is suitable for concrete DTO classes that Jackson can construct.

For generated Protobuf `MessageLite` classes:

```xml
<dependency>
  <groupId>io.github.rajatpuri</groupId>
  <artifactId>agnostic-cache-codec-protobuf</artifactId>
  <version>1.0-SNAPSHOT</version>
</dependency>
```

```java
properties.setProperty("cache.serializer", "protobuf");
Cache<OrderMessage> orders = manager.getCache("orders", OrderMessage.class);
```

Do not change the serializer while old entries remain under the same namespace unless the application can tolerate misses or serialization errors. Prefer clearing the affected namespace or using a new namespace during a format migration.

## Production Checklist

- Give every application or deployment domain a stable, unique `cache.namespace`.
- Decide explicitly between best-effort and fail-fast behavior.
- Keep Redis passwords outside source code and committed property files.
- Use Redis TLS and backend authentication where required.
- Treat namespaces as key-isolation identifiers, not as authorization boundaries.
- Apply backend encryption at rest and avoid caching sensitive values unless the deployment's access controls permit it; PACH does not encrypt payloads itself.
- Use Hazelcast TCP modes only with explicit cluster names and endpoints.
- Select a serializer appropriate for the value type and trust boundary.
- Treat the backing database or service as the system of record.
- Invalidate or refresh cache entries when authoritative data changes.
- Call `CacheBootstrap.shutdown()` during application shutdown.
- Test backend-unavailable behavior before production rollout.
