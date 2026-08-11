# Contributing

Contributions are welcome through focused pull requests.

## Development

1. Use JDK 11 or newer and the included Maven Wrapper.
2. Create a branch from `main` and keep changes scoped to one concern.
3. Add or update tests for observable behavior.
4. Run `./mvnw -ntp clean verify` before opening a pull request.
5. Run `./mvnw -ntp -Pintegration verify` for Redis or Hazelcast topology changes. Docker is required for Redis integration tests.

Public API and SPI changes should preserve provider independence and Java 11 compatibility. Do not commit credentials, cache values, backend dumps, generated build output, or local configuration containing secrets.

## Pull Requests

Describe the problem, the chosen behavior, and the verification performed. Keep formatting-only work separate from functional changes. By contributing, you agree that your contribution is licensed under Apache License 2.0.
