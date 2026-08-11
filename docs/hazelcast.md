# Hazelcast Topologies

The Hazelcast provider stores PACH envelope bytes in namespace-scoped `IMap` instances. Select it with:

```properties
cache.provider=hazelcast
cache.serializer=jdk
cache.namespace=my-service
```

Hazelcast settings can be supplied as Java properties, JVM system properties, or explicit environment aliases.

## Embedded Local

`embedded-local` starts one standalone member owned by the cache manager. Multicast, cloud discovery, auto-detection, and TCP joining are disabled, so independently started processes do not discover each other.

```properties
cache.hazelcast.mode=embedded-local
cache.hazelcast.instanceName=my-service-cache
cache.hazelcast.port=5701
cache.hazelcast.portAutoIncrement=true
cache.hazelcast.backupCount=0
```

This mode is useful for local development, tests, and process-local distributed data structures. Closing the manager shuts down the member.

## TCP Members

`member-tcp` starts an owned Hazelcast member and joins only the explicit member list. Every member must use the same cluster name and compatible namespace/map configuration.

```properties
cache.hazelcast.mode=member-tcp
cache.hazelcast.clusterName=orders-cache
cache.hazelcast.instanceName=orders-member-1
cache.hazelcast.port=5701
cache.hazelcast.portAutoIncrement=false
cache.hazelcast.members=10.20.0.11:5701,10.20.0.12:5701
cache.hazelcast.connectionTimeoutMs=5000
```

Discovery mechanisms other than the configured TCP list are disabled. Closing the cache manager shuts down the member created by that manager.

## TCP Client

`client-tcp` starts a Hazelcast client and connects only to explicit member addresses. It does not create or join as a cluster member.

```properties
cache.hazelcast.mode=client-tcp
cache.hazelcast.clusterName=orders-cache
cache.hazelcast.instanceName=orders-client
cache.hazelcast.addresses=10.20.0.11:5701,10.20.0.12:5701
cache.hazelcast.connectionTimeoutMs=2000
cache.hazelcast.clusterConnectTimeoutMs=10000
```

The per-attempt connection timeout cannot exceed the total cluster connection timeout. Startup is synchronous and bounded by those settings. Closing the manager shuts down the client.

## Property Reference

| Property | Default | Valid values / purpose |
| --- | --- | --- |
| `cache.hazelcast.mode` | `embedded-local` | `embedded-local`, `member-tcp`, or `client-tcp`. |
| `cache.hazelcast.instanceName` | `cache-instance` | Local Hazelcast instance/client name. |
| `cache.hazelcast.clusterName` | generated locally; `dev` for TCP | Shared cluster identity. Set explicitly for TCP modes. |
| `cache.hazelcast.port` | `5701` | Member bind port, `1..65535`. |
| `cache.hazelcast.portAutoIncrement` | `true` | Allow a member to try subsequent ports. |
| `cache.hazelcast.members` | required in `member-tcp` | Comma-separated `host:port` member list. |
| `cache.hazelcast.addresses` | required in `client-tcp` | Comma-separated `host:port` client targets. |
| `cache.hazelcast.connectionTimeoutMs` | `5000` | Connection timeout, `1..300000`. |
| `cache.hazelcast.clusterConnectTimeoutMs` | `10000` | Total client startup timeout, `1..300000`. |
| `cache.hazelcast.backupCount` | `1` | Member map synchronous backups, `0..6`. |
| `cache.hazelcast.maxEntries` | `10000` | Eviction size threshold, at least `1`. |
| `cache.hazelcast.ttlSeconds` | `0` | Provider-native map default TTL; `0` disables it. |
| `cache.hazelcast.evictionPolicy` | `LRU` | Hazelcast `EvictionPolicy` name such as `LRU`, `LFU`, or `NONE`. |
| `cache.hazelcast.maxSizePolicy` | `PER_NODE` | Hazelcast `MaxSizePolicy` name. |

Environment aliases follow an explicit registry: `CACHE_HAZELCAST_MODE`, `CACHE_HAZELCAST_INSTANCE_NAME`, `CACHE_HAZELCAST_CLUSTER_NAME`, `CACHE_HAZELCAST_PORT`, `CACHE_HAZELCAST_PORT_AUTO_INCREMENT`, `CACHE_HAZELCAST_MEMBERS`, `CACHE_HAZELCAST_ADDRESSES`, `CACHE_HAZELCAST_CONNECTION_TIMEOUT_MS`, `CACHE_HAZELCAST_CLUSTER_CONNECT_TIMEOUT_MS`, `CACHE_HAZELCAST_BACKUP_COUNT`, `CACHE_HAZELCAST_MAX_ENTRIES`, `CACHE_HAZELCAST_TTL_SECONDS`, `CACHE_HAZELCAST_EVICTION_POLICY`, and `CACHE_HAZELCAST_MAX_SIZE_POLICY`.

Member-side map settings are applied to namespace-specific values and sets map wildcards. A `client-tcp` process cannot install these settings on remote members; configure equivalent map policies on the Hazelcast cluster itself.

Endpoints accept DNS names, IPv4, and bracketed IPv6 such as `[::1]:5701`. Duplicate endpoints are removed while preserving order. Arbitrary Hazelcast XML/YAML passthrough is not supported.

## Isolation And Lifecycle

Each logical cache uses separate values and sets maps derived from the configured namespace and cache name. Names are Base64 URL encoded to avoid delimiter collisions. `clear()` clears only those two maps and does not destroy distributed objects or enumerate unrelated maps.

Application values are serialized by the selected PACH serializer and stored as `byte[]`; Hazelcast native object serialization is not used for cached values. String sets use an independently isolated map and locked read-copy-write updates.

Entry-specific TTL is applied in milliseconds. Remaining TTL is calculated from Hazelcast's distributed entry metadata and can be observed from another connected member or client.

## Production Notes

- Use explicit, stable cluster names and endpoint lists for TCP modes.
- Set `portAutoIncrement=false` when orchestration requires deterministic ports.
- Configure authentication, encryption, network exposure, and member-side map policy in the Hazelcast deployment; PACH does not expose arbitrary native configuration.
- Treat the selected namespace as part of the storage compatibility contract.
- Do not run shaded and unshaded Hazelcast provider implementations together.
- PACH pins Hazelcast 5.3.8 because Hazelcast 5.4 and later require Java 17, while this project publishes Java 11-compatible bytecode.
