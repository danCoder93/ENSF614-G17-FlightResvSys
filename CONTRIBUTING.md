# Contributing

Start with the [README quick start](./README.md#quick-start) to install JDK 21 and build or run the app. Use `./gradlew` for documented Gradle tasks; in Windows PowerShell, use `./gradlew.bat`.

| Guide | Use it for |
| --- | --- |
| [Development workflow](./docs/contributing/workflow.md) | Build, test, and format changes |
| [Architecture and conventions](./docs/contributing/architecture.md) | Package boundaries, dependency direction, and Java style |
| [Persistence development](./docs/contributing/persistence.md) | JPA mappings, transactions, SQLite, and Flyway migrations |
| [Domain-to-persistence mapping example](./docs/contributing/domain-to-persistence-mapping.md) | Follow the implemented login and registration paths through the layers |
| [Account and customer integration](./docs/design/package-a-access.md) | Session, authorization, profile, and role-promotion contracts for feature owners |
| [Dependencies and packaging](./docs/contributing/packaging.md) | Dependency locks, generated files, and distributions |

Keep changes focused on the assigned feature. Coordinate shared interfaces and schema changes with affected package owners.
