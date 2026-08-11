# Release Guide

Releases target Maven Central through the Central Publisher Portal. Publishing is intentionally manual: the Maven plugin uploads and validates a deployment, then a maintainer reviews and publishes it in the Portal.

## One-Time Setup

1. Verify the `io.github.rajatpuri` namespace in the Central Publisher Portal.
2. Generate a Central user token and store it under server ID `central` in the local Maven `settings.xml`.
3. Create a GPG signing key, publish its public key, and configure the private key locally. Never commit tokens, private keys, or passphrases.

Example Maven server entry:

```xml
<server>
  <id>central</id>
  <username>${env.CENTRAL_USERNAME}</username>
  <password>${env.CENTRAL_PASSWORD}</password>
</server>
```

## Release Procedure

1. Confirm `main` is clean and CI is green.
2. Run `./mvnw -ntp clean verify` and `CI=true ./mvnw -ntp -Pintegration verify` on a Docker-capable host.
3. Replace `1.0-SNAPSHOT` with the intended immutable release version and update truthful documentation.
4. Inspect source, Javadoc, normal, and shaded artifacts with `./mvnw -ntp -Prelease -Dgpg.skip=true clean verify`. In PowerShell, quote the system property: `mvnw.cmd -ntp -Prelease "-Dgpg.skip=true" clean verify`.
5. Commit the version, create a signed tag, and run `./mvnw -ntp -Prelease clean deploy` from that exact revision.
6. Review the validated deployment in the Central Portal before publishing it.
7. Confirm the coordinates resolve from Maven Central, publish GitHub release notes, then advance the project to the next snapshot version.

Maven Central releases cannot be replaced or deleted. Never release from an uncommitted working tree, reuse a version, or enable automatic publishing without a separate review process.
