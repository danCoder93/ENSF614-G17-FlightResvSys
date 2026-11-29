# Contributing

Start with the [README quick start](./README.md#quick-start) to install JDK 21 and build or run the app. Use `./gradlew` for documented Gradle tasks; in Windows PowerShell, use `./gradlew.bat`.

| Guide | Use it for |
| --- | --- |
| [Development workflow](./docs/contributing/workflow.md) | Build, test, and format changes |
| [Code organization and conventions](./docs/contributing/code-organization.md) | Source layout, dependency direction, and Java style |
| [Persistence development](./docs/contributing/persistence.md) | JPA mappings, transactions, SQLite, and Flyway migrations |
| [Domain-to-persistence mapping example](./docs/contributing/domain-to-persistence-mapping.md) | Follow the implemented login and registration paths through the layers |
| [Dependencies and packaging](./docs/contributing/packaging.md) | Dependency locks, generated files, and distributions |

Keep changes focused on the assigned feature. Coordinate shared interfaces and schema changes with affected package owners.

Before changing behavior, review the relevant [system and feature designs](./docs/design/README.md), or browse the complete [documentation index](./docs/README.md).
