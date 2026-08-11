# PACH: Provider-Agnostic Cache

[![Java 11](https://img.shields.io/badge/Java-11%2B-007396)](https://openjdk.org/projects/jdk/11/)
[![CI](https://github.com/RajatPuri09/provider-agnostic-cache/actions/workflows/ci.yml/badge.svg)](https://github.com/RajatPuri09/provider-agnostic-cache/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

PACH is a framework-neutral Java cache library that keeps backend selection and binary serialization independent. Applications use one typed synchronous API while configuration selects Redis, Hazelcast, or the no-op provider and JDK, CBOR, or Protobuf serialization.

The project demonstrates Java SPI discovery, deterministic plugin selection, namespace isolation, lifecycle management, backend failure policies, topology testing, and conflict-isolated packaging without requiring Spring or Jakarta APIs.

## Status

The current version is `1.0-SNAPSHOT` and is built from this Maven reactor. The coordinates below are truthful project coordinates, but they are not published to Maven Central yet. Run `./mvnw install` (or `mvnw.cmd install` on Windows) before consuming them from another local project.

## Quick Start

For installation, provider setup, imports, complete API examples, lifecycle handling, and direct JAR classpath instructions, see the [application usage guide](docs/usage-guide.md).

Use the convenience dependency for bootstrap, both providers, and the default JDK serializer:

```xml
<dependency>
  <groupId>io.github.rajatpuri</groupId>
  <artifactId>agnostic-cache-bundle</artifactId>
  <version>1.0-SNAPSHOT</version>
</dependency>
```

The application code remains the same when the provider or serializer changes:

```java
import io.github.rajatpuri.cache.Cache;
import io.github.rajatpuri.cache.CacheManager;
import io.github.rajatpuri.cache.bootstrap.CacheBootstrap;

import java.time.Duration;
import java.util.Properties;

Properties properties = new Properties();
properties.setProperty("cache.provider", "hazelcast");
properties.setProperty("cache.serializer", "jdk");
properties.setProperty("cache.namespace", "orders-service");
properties.setProperty("cache.hazelcast.mode", "embedded-local");

try {
    CacheManager manager = CacheBootstrap.start(properties);
    Cache<String> orders = manager.getCache("orders", String.class);

    orders.put("order-1007", "READY", Duration.ofMinutes(10));
    String status = orders.get("order-1007");
} finally {
    CacheBootstrap.shutdown();
}
```

Call `CacheBootstrap.start` once per application classloader. Repeated calls reuse the manager only when the effective configuration is identical. `CacheBootstrap.shutdown()` is idempotent and releases provider resources.

## Configuration

Configuration sources are merged from lowest to highest precedence:

1. Safe framework defaults.
2. Every classpath `application.properties`, sorted by normalized resource URL.
3. The file named by JVM property `cache.config.file` (a filesystem path or `classpath:name`).
4. Properties passed to `CacheBootstrap.start(Properties)`.
5. Supported environment variables.
6. JVM system properties beginning with `cache.`.

Only `cache.*` entries are loaded. Unknown framework and built-in provider keys and non-string cache values fail validation; a selected third-party provider may define keys below `cache.<provider-id>.*`. Caller-supplied `Properties` are never mutated. Environment aliases are explicit rather than inferred, so camel-case keys map deterministically. `CacheConfig#diagnosticProperties()` redacts credentials and URI user information.

| Property | Environment variable | Default | Meaning |
| --- | --- | --- | --- |
| `cache.enabled` | `CACHE_ENABLED` | `true` | Set `false` to use no-op caching without loading plugins. |
| `cache.namespace` | `CACHE_NAMESPACE` | `default` | Isolates physical keys and maps between applications. |
| `cache.provider` | `CACHE_PROVIDER` | `noop` | `noop`, `redis`, or `hazelcast`. |
| `cache.serializer` | `CACHE_SERIALIZER` | `jdk` | `jdk`, `cbor`, or `protobuf` when its module is present. |
| `cache.failFast` | `CACHE_FAIL_FAST` | `false` | Throw configuration/operation errors instead of falling back or returning misses. |
| `cache.logFailures` | `CACHE_LOG_FAILURES` | `true` | Permit warning logs for suppressed failures without exposing values or credentials. |
| `cache.default.ttl` | `CACHE_DEFAULT_TTL` | `5m` | Default positive TTL for value entries. |
| `cache.ttl.<cacheName>` | none | default TTL | Per-cache TTL override. |
| `cache.config.file` | none | none | Explicit `.properties` file or unique `classpath:name` resource. |

Durations accept ISO-8601 values such as `PT30S`, integer seconds, or the suffixes `ms`, `s`, `m`, and `h`. TTL values must be positive and cannot exceed 100 years.

Redis configuration:

| Property | Environment variable | Default |
| --- | --- | --- |
| `cache.redis.host` | `CACHE_REDIS_HOST` | `localhost` |
| `cache.redis.port` | `CACHE_REDIS_PORT` | `6379` |
| `cache.redis.timeoutMs` | `CACHE_REDIS_TIMEOUT_MS` | `200` |
| `cache.redis.ssl` | `CACHE_REDIS_SSL` | `false` |
| `cache.redis.auth.enabled` | `CACHE_REDIS_AUTH_ENABLED` | `false` |
| `cache.redis.auth.username` | `CACHE_REDIS_AUTH_USERNAME` | blank |
| `cache.redis.auth.password` | `CACHE_REDIS_AUTH_PASSWORD` | blank |
| `cache.redis.scanCount` | `CACHE_REDIS_SCAN_COUNT` | `250` |

Authentication requires an explicit `cache.redis.auth.enabled=true` and a nonblank password. A blank username selects password-only authentication; a username selects Redis ACL authentication. TLS uses Lettuce's normal certificate and hostname verification. There is no trust-all mode.

Hazelcast supports `embedded-local`, `member-tcp`, and `client-tcp` modes. Every Hazelcast property has the explicit uppercase environment alias documented in the [Hazelcast topology guide](docs/hazelcast.md).

## Cache Semantics

- `getCache(name, type)` registers one top-level value type per logical cache name. Requesting the same name with another class fails immediately.
- `getAll(keys)` preserves input order and returns `null` in positions where a value is absent.
- `put(key, value)` uses the per-cache or default TTL; the overload accepts a positive entry-specific TTL.
- `ttlInSeconds(key)` rounds remaining positive milliseconds up and returns `null` for missing, expired, or non-observable TTLs.
- String-set operations are separate from typed values and return defensive, unmodifiable snapshots.
- `clear()` removes only the selected namespace and logical cache, including its values and sets.
- Keys, cache names, namespaces, members, values, and TTLs are validated before backend work.
- Managers and cache handles reject operations after shutdown.

Redis uses millisecond expiry, `MGET` for batch reads, and cursor-based `SCAN` followed by bounded `UNLINK` batches for clearing. It falls back to `DEL` when `UNLINK` is unavailable and never uses the blocking `KEYS` command.

Hazelcast stores serialized `byte[]` values rather than application objects. Entry expiry uses millisecond TTL, and remaining TTL is read from Hazelcast entry metadata so another member or client can observe it.

## Failure Policy

With `cache.failFast=false`, bootstrap failures return the canonical no-op manager and recoverable backend read/write failures are suppressed according to the provider contract. With `cache.failFast=true`, startup failures become `CacheConfigurationException`, backend failures become `CacheOperationException`, and incompatible or corrupt payloads become `CacheSerializationException`.

Validation and unsupported-type errors always throw. Best-effort mode is intended to keep cache availability from becoming application availability; it is not a data durability guarantee.

## Serializer Plugins

Every new value is wrapped in a provider-independent `PACH` version 1 envelope containing the selected serializer ID and payload length. Changing serializers while old entries remain produces misses in best-effort mode or serialization errors in fail-fast mode, never unchecked casts.

| ID | Artifact | Supported values |
| --- | --- | --- |
| `jdk` | `agnostic-cache-codec-jdk` | Top-level classes implementing `Serializable`. Reads legacy unframed Java streams. |
| `cbor` | `agnostic-cache-codec-cbor` | Concrete classes and common shapes Jackson CBOR can construct from a top-level `Class<V>`. |
| `protobuf` | `agnostic-cache-codec-protobuf` | Generated `MessageLite` classes exposing static `parseFrom(byte[])`. |

Add an optional serializer alongside the convenience dependency and select it with `cache.serializer`:

```xml
<dependency>
  <groupId>io.github.rajatpuri</groupId>
  <artifactId>agnostic-cache-codec-cbor</artifactId>
  <version>1.0-SNAPSHOT</version>
</dependency>
```

JDK deserialization applies an `ObjectInputFilter` limiting depth to 32, references to 100,000, array length to 1,000,000, and stream bytes to 64 MiB. It also rejects proxy classes and known execution-capable class families. These controls reduce risk but do not make Java serialization safe for untrusted bytes; use only application-controlled cache data and prefer CBOR or Protobuf when a schema-oriented format is appropriate.

## Packaging Options

- **Convenience:** `agnostic-cache-bundle` brings bootstrap, Redis, Hazelcast, and JDK serialization.
- **Modular:** combine `agnostic-cache-api`, `agnostic-cache-spi`, `agnostic-cache-bootstrap`, one or more provider artifacts, and the selected serializer artifacts.
- **Conflict isolation:** use `agnostic-cache-runtime:shaded` with API, SPI, bootstrap, SLF4J API, and a serializer. The classifier relocates provider implementation libraries and merges Java service descriptors.

When resolving the shaded classifier through Maven, exclude the normal provider artifacts inherited from the runtime POM:

```xml
<dependency>
  <groupId>io.github.rajatpuri</groupId>
  <artifactId>agnostic-cache-runtime</artifactId>
  <version>1.0-SNAPSHOT</version>
  <classifier>shaded</classifier>
  <exclusions>
    <exclusion>
      <groupId>io.github.rajatpuri</groupId>
      <artifactId>agnostic-cache-provider-redis</artifactId>
    </exclusion>
    <exclusion>
      <groupId>io.github.rajatpuri</groupId>
      <artifactId>agnostic-cache-provider-hazelcast</artifactId>
    </exclusion>
  </exclusions>
</dependency>
```

Do not place shaded and unshaded provider implementations on the same runtime classpath.

## Build And Verification

Windows:

```powershell
.\mvnw.cmd -ntp clean verify
.\mvnw.cmd -ntp -Pintegration verify
```

Linux and macOS:

```sh
./mvnw -ntp clean verify
./mvnw -ntp -Pintegration verify
```

The default build requires no external backend. It enforces Java 11 dependency bytecode and at least 80% line coverage independently in API, SPI, bootstrap, and all serializer modules. It also runs unit tests, the shared no-op/Hazelcast provider contract, SPI discovery checks, shaded-artifact inspection, isolated-classloader packaging tests, and an actual cache round trip through relocated Hazelcast classes.

The integration profile adds Redis Testcontainers and Hazelcast TCP member/client topology tests. Docker-dependent tests skip locally when Docker is unavailable; an integration run with `CI=true` treats unavailable Docker as a failure. See [verification notes](docs/verification.md) for the tested matrix.

## Scope

PACH deliberately provides a small synchronous core. Spring/JCache adapters, asynchronous APIs, L1 caching, metrics, tracing, transactions, backend failover, and backend-native public APIs are outside version 1.

## License

Licensed under the [Apache License 2.0](LICENSE).
