# Contributing

Use the [README quick start](./README.md#quick-start) for prerequisites, first build, and platform-specific command syntax. This guide covers how to develop a feature, integrate it with the shared scaffold, and package the application.

## Developer workflow

Before sharing a change, format the Java files and run the normal build:

```sh
./gradlew spotlessApply
./gradlew build
```

The build compiles the application, runs JUnit tests, and checks formatting. It does not modify source files to fix formatting; run `spotlessApply` when the check reports differences.

| Command | Purpose |
| --- | --- |
| `./gradlew test` | Run the JUnit suite |
| `./gradlew test --tests 'data.sqlite.DatabaseSettingsTest'` | Run an existing test class; substitute your own fully qualified test name |
| `./gradlew spotlessCheck` | Check Java formatting without editing files |
| `./gradlew run` | Start the desktop application |

Keep changes focused on the assigned feature. Coordinate shared interfaces and schema changes with the affected package owners. Include relevant tests and documentation with behavior changes.

## Architecture and ownership

Preserve the language-agnostic layer folders. Java packages mirror paths beneath the `src` source root, such as `business.domain.flight`; do not introduce a second `src/main/java` tree.

| Responsibility | Location | Future feature example |
| --- | --- | --- |
| Swing views and event wiring | [src/presentation/](./src/presentation/) | `flight/FlightSearchPanel.java` |
| Use cases and coordination | [src/business/application/](./src/business/application/) | `flight/SearchFlights.java` |
| Domain objects and rules | [src/business/domain/](./src/business/domain/) | `flight/Flight.java` |
| Repository and service contracts | [src/business/interfaces/](./src/business/interfaces/) | `flight/FlightRepository.java` |
| Persistence models and adapters | [src/data/](./src/data/) | `jpa/flight/FlightEntity.java` |
| Tests | [tests/](./tests/) | Mirror the production package path |

Dependency direction:

```text
presentation -> business.application -> business.domain
                         |                   ^
                         v                   |
                 business.interfaces <--- data
```

- Presentation code calls application operations and renders their results.
- Application code coordinates use cases through business interfaces.
- Domain code contains business rules and remains independent of Swing, JDBC, and JPA.
- Data adapters implement business contracts. Repository interfaces exchange domain objects; persistence entities stay inside the data layer.
- The launcher/composition root may reference concrete data implementations to wire the application.

The Package A owner maintains the shared scaffold for all teammates. Feature ownership remains:

| Package | Feature area |
| --- | --- |
| A | Authentication, roles, customers, and promotions |
| B | Flights, routes, aircraft, schedules, and search |
| C | Reservations, booking lifecycle, confirmations, and history |
| D | Simulated payments and its assigned database work |

Record shared design decisions in [docs/design/](./docs/design/). Local ignored notes are not a team-wide source of build or runtime configuration.

## Coding conventions

Use lower-case package names, `UpperCamelCase` types, and `lowerCamelCase` methods and variables. Keep feature rules in the domain and use-case layers rather than Swing event handlers or persistence entities.

Spotless applies the pinned Google Java Format version to Java files under [src/](./src/) and [tests/](./tests/). Let the formatter determine indentation, wrapping, and imports; [EditorConfig](./.editorconfig) provides matching editor defaults. Formatting checks do not replace tests or code review.

Create and update Swing components on the event-dispatch thread. Keep blocking database work off that thread.

## Persistence and migrations

The scaffold uses JDBC through Xerial's open-source Apache 2.0 [SQLite driver](https://github.com/xerial/sqlite-jdbc), with no ODBC driver or DSN setup. Use the shared `DataSource`; the [README](./README.md#local-database) owns the database-location and override instructions.

### Add persistence mappings

1. Keep business-domain objects plain. Add separate JPA entities and handwritten conversions in the data layer as the feature model is agreed.
2. Annotate persistence types with `@Entity`, `@Embeddable`, `@MappedSuperclass`, or `@Converter` as appropriate.
3. Run the normal build. The [descriptor task](./buildSrc/src/main/java/buildlogic/GenerateJpaPersistenceDescriptor.java) scans compiled application classes and generates `build/generated/resources/jpa/META-INF/persistence.xml` automatically before main resource processing. No manual class list is required.

Maintain persistence-unit settings in [persistence.xml.template](./resources/META-INF/persistence.xml.template). Do not edit or commit the generated descriptor. The same generation step feeds `run`, `test`, and application distributions.

The application owns one `EntityManagerFactory`. Create and close entity managers within their operations; do not share them across threads. Feature transaction boundaries are designed with the use cases that need them.

### Add schema changes

Place versioned SQL migrations in [resources/db/migration/](./resources/db/migration/) using `V<number>__description.sql` names. Coordinate version numbers and shared schema changes with other owners before merging.

Flyway runs before Hibernate and is the only mechanism for changing a persistent schema. Applied migrations are append-only: add a new migration for later changes. Keep Hibernate automatic schema creation/update disabled and keep entity mappings consistent with the migrations.

The scaffold starts without feature migrations. When adding the first one, verify both its discovery and its inclusion in the packaged application; a successful call with no migrations does not prove packaging is correct.

### Test SQLite mappings

Use temporary SQLite files for data-layer tests, such as JUnit's `@TempDir`; do not use a developer's normal database. Test the actual mappings, relationships, queries, and transaction behavior introduced by the feature.

The disposable compatibility probe found that a direct `LocalDate` mapping to a `TEXT` column did not round-trip with the pinned Hibernate SQLite dialect. An explicit `AttributeConverter<LocalDate, String>` storing ISO-8601 text passed that probe. This finding applies to that tested mapping; verify the concrete column type and mapping when adding date fields.

## Build inputs and local outputs

| Commit | Build locally and keep ignored |
| --- | --- |
| Application source, tests, and test fixtures | Compiled classes, application JARs, reports, and distributions |
| Runtime resources, templates, and SQL migrations | Generated JPA descriptors |
| Build scripts, [buildSrc/](./buildSrc/) source, and the [version catalog](./gradle/libs.versions.toml) | Gradle caches and build output, including those under `buildSrc/` |
| Wrapper scripts, properties, and **Wrapper JAR** | Local database files and journals, development environments, and IDE output |
| Dependency lockfiles and shared documentation | Generated submission archives |

The Wrapper JAR and lockfiles are intentionally versioned build inputs. [`.gitignore`](./.gitignore) covers the local outputs; it does not remove files already tracked by Git. Keep source files, templates, and migration scripts out of generated-output directories.

For intentional dependency changes, edit the version catalog or formatter configuration, then regenerate lock state:

```sh
./gradlew dependencies --write-locks
```

Review and commit the changed dependency declarations and lockfiles together. Do not edit lockfiles by hand.

## Packaging

| Command | Output |
| --- | --- |
| `./gradlew installDist` | Unpacked application under `build/install/flight-reservation-system/` |
| `./gradlew distZip` | Versioned application ZIP under `build/distributions/` |
| `./gradlew sourceZip` | Source ZIP under `build/distributions/`, including test resources, shared docs, build logic, configuration, and Wrapper files |

Application distributions bundle the application and dependency JARs, but require Java 21 on the target machine. A graphical desktop is required to launch Swing.

After `installDist`, launch:

```sh
# macOS/Linux
build/install/flight-reservation-system/bin/flight-reservation-system
```

```powershell
# Windows PowerShell
.\build\install\flight-reservation-system\bin\flight-reservation-system.bat
```

For a `distZip` archive, extract it with your operating system's archive tool, change into the extracted application directory, and run `./bin/flight-reservation-system` on macOS/Linux or `.\bin\flight-reservation-system.bat` in PowerShell.

The source ZIP contains build inputs rather than generated application binaries; recipients build it locally with the Wrapper. Confirm any course-specific submission layout before handing it in.
