# ENSF 614 — Group 17 Flight Reservation System

A standalone desktop flight reservation project using Java 21, Swing/FlatLaf, SQLite, Flyway, and Hibernate/JPA.

**Current status:** The application provides customer registration, sign-in/out, customer profile management, staff-assisted registration, administrator role promotion, monthly promotional news, flight search, booking and reservation management, simulated payment, and a shared role-aware Swing window.

## Quick start

Install JDK 21 and select it for your terminal and IDE's Gradle JVM. Running the application requires a graphical desktop. The first build needs internet access to download the pinned Gradle distribution and dependencies; a separate Gradle installation is not required.

From the repository root:

```sh
./gradlew build
./gradlew run
```

In Windows PowerShell, use `.\gradlew.bat` in place of `./gradlew` for every documented Gradle command. `build` compiles the application and runs its tests and formatting checks.

For feature placement, coding conventions, testing, and packaging, see [Contributing](./CONTRIBUTING.md).

## Local database

The application creates a SQLite file at `~/.flight-resv/flight-reservation.db` by default. Accounts and changes are saved in this local file between launches. No database server installation is needed.

Set `FLIGHT_RESV_DB_PATH` to use another location:

```sh
# macOS/Linux
FLIGHT_RESV_DB_PATH=/tmp/flight-reservation.db ./gradlew run
```

```powershell
# Windows PowerShell
$env:FLIGHT_RESV_DB_PATH = "$env:TEMP\flight-reservation.db"
.\gradlew.bat run
```

Startup updates an existing database before opening the login screen. Keep your database to retain your data; a new database receives the demonstration records.

## Accounts and profiles

Each application launch opens the login screen. For the course demonstration, use the seeded accounts:

| Role | Email | Password |
| --- | --- | --- |
| Customer | `avery.morgan@flight-resv.test` | `Demo-Customer-01-2026!` |
| Flight agent | `taylor.brooks@flight-resv.test` | `Demo-Agent-2026!` |
| Administrator | `alex.chen@flight-resv.test` | `Demo-Admin-2026!` |

Other demonstration accounts and example bookings are listed in [Demo data](./docs/reference/demo-data.md#demo-accounts-and-booking-scenarios).

## Repository guide

| Location | Purpose |
| --- | --- |
| [src/](./src/) | Presentation, business, and data layers |
| [resources/](./resources/) | Runtime resources, migration scripts, and the JPA descriptor template |
| [tests/](./tests/) | JUnit tests; future fixtures belong in `tests/resources/` |
| [buildSrc/](./buildSrc/) | Gradle task code that generates JPA registration metadata |
| [docs/](./docs/) | Development guides, system and feature design, UML sources, and reference material |

## Project documentation

Browse the complete [documentation index](./docs/README.md).

| Area | Documentation |
| --- | --- |
| Contributing | [Development workflow](./docs/contributing/workflow.md), [code organization and conventions](./docs/contributing/code-organization.md), [persistence development](./docs/contributing/persistence.md), and [packaging](./docs/contributing/packaging.md) |
| System design | [Architecture overview](./docs/design/architecture.md) and [data model](./docs/design/data-model.md) |
| Feature design | [Accounts and access](./docs/design/features/accounts-and-access.md) and [monthly promotions](./docs/design/features/monthly-promotions.md) |
| UML | [Diagram source and export conventions](./docs/design/uml/README.md) |
| Reference | [Demo data and scenarios](./docs/reference/demo-data.md) and [database migration catalogue](./resources/db/migration/README.md) |

See the [contributor guide](./CONTRIBUTING.md) for the recommended development entry point.
