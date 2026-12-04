# Development workflow

## Before sharing a change

Use the Gradle Wrapper from the repository root:

```sh
./gradlew spotlessApply
./gradlew build
```

**NOTE:** Both the application and the build logic require JDK 21.

`build` compiles the application, runs JUnit tests, and checks formatting. To run one test class, use its fully qualified name:

```sh
./gradlew test --tests 'data.sqlite.DatabaseSettingsTest'
```

Use `./gradlew spotlessCheck` to check formatting without changing files, and `./gradlew run` to launch the desktop app. In Windows PowerShell, replace `./gradlew` with `.\gradlew.bat`.

Keep changes focused on the assigned feature. Include relevant tests and documentation when behavior changes, and coordinate shared contracts or schema changes with affected package owners.

---

## Related documentation

[Documentation index](../README.md) · [Code organization](./code-organization.md) · [Dependencies and packaging](./packaging.md) · [Project README](../../README.md)
