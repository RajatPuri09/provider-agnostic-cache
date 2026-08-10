# Provider-Agnostic Cache Framework

A Java 11 cache library that lets applications choose the cache backend and binary serializer independently through configuration and Java SPI.

This repository is being implemented in small, buildable tranches, with each commit introducing a tested capability.

## Build

```powershell
.\mvnw.cmd -ntp clean verify
```

On Unix-like shells:

```sh
./mvnw -ntp clean verify
```

