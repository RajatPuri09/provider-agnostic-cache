# Verification Matrix

PACH separates backend-free verification from tests requiring optional infrastructure.

## Default Build

```powershell
.\mvnw.cmd -ntp clean verify
```

The default reactor verifies:

- Java 11 compilation across all modules.
- Java 11 dependency-bytecode compatibility through Maven Enforcer.
- At least 80% line coverage checked separately for API, SPI, bootstrap, JDK, CBOR, and Protobuf modules.
- API validation, no-op behavior, lifecycle, and typed cache registration.
- Provider and serializer SPI discovery.
- PACH envelope validation and physical naming rules.
- JDK, CBOR, and Protobuf serializer round trips and invalid payload handling.
- Redis command behavior through unit-test fakes.
- Hazelcast `embedded-local` behavior without Docker.
- The reusable provider contract against no-op and embedded Hazelcast.
- Dependency-only convenience packaging.
- Modular and shaded isolated classpaths.
- Merged service descriptors, relocated backend classes, and stripped signatures.
- A real embedded Hazelcast put/get through the relocated shaded runtime.

## Integration Profile

```powershell
.\mvnw.cmd -ntp -Pintegration verify
```

The profile additionally verifies:

- Redis against a disposable Testcontainers instance.
- The reusable stateful provider contract against Redis.
- Two Hazelcast TCP members sharing data.
- A Hazelcast TCP client sharing data with a member.
- Wrong-cluster and unreachable-client startup behavior.
- Bounded startup and owned-resource shutdown.

Docker-dependent tests skip only when Docker is unavailable outside CI. Set `CI=true` with the integration profile to require Docker and fail when it cannot start.

GitHub Actions runs the default reactor on Java 11 and Java 21. A separate Java 11 job runs this integration profile with Docker required, so Redis verification cannot silently skip in CI.

## Dependency And Artifact Inspection

```powershell
.\mvnw.cmd -ntp verify dependency:tree -DskipTests -DskipITs
jar tf agnostic-cache-runtime\target\agnostic-cache-runtime-1.0-SNAPSHOT-shaded.jar
```

The shaded runtime must contain relocated Hazelcast/Lettuce dependencies and merged provider service declarations. It must not embed PACH API/SPI classes, SLF4J, signatures, or original backend package paths.

The convenience artifact is intentionally an empty dependency carrier. Its value is its transitive dependency graph: bootstrap, both provider implementations, and JDK serialization.
