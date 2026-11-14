# Contributing

Start with the [README quick start](./README.md#quick-start) to install JDK 21 and build or run the app. Use `./gradlew` for documented Gradle tasks; in Windows PowerShell, use `./gradlew.bat`.

| Guide | Use it for |
| --- | --- |
| [Development workflow](./docs/contributing/workflow.md) | Build, test, and format changes |
| [Architecture and conventions](./docs/contributing/architecture.md) | Package boundaries, dependency direction, and Java style |
| [Persistence development](./docs/contributing/persistence.md) | JPA mappings, transactions, SQLite, and Flyway migrations |
| [Domain-to-persistence mapping example](./docs/contributing/domain-to-persistence-mapping.md) | See how a login request and account model map to a database table |
| [Dependencies and packaging](./docs/contributing/packaging.md) | Dependency locks, generated files, and distributions |

Keep changes focused on the assigned feature. Coordinate shared interfaces and schema changes with affected package owners.
