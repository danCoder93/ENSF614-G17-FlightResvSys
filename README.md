# ENSF 614 — Group 17 Flight Reservation System

A standalone desktop flight reservation project using Java 21, Swing/FlatLaf, SQLite, Flyway, and Hibernate/JPA.

**Current status:** Package A provides customer registration, sign-in/out, customer profile management, staff-assisted registration, administrator role promotion, and a shared role-aware Swing window. Flight search, bookings, payments, and flight administration remain with Packages B–D.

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

Each application launch opens the login screen. For the course demonstration, use the seeded administrator account:

```text
Email:    demo.admin@flight-resv.test
Password: Demo-Admin-2026!
```

Other demonstration accounts and example bookings are listed in the [baseline dataset guide](./docs/design/global-baseline-dataset.md#demo-accounts-and-booking-scenarios).


## Repository guide

| Location | Purpose |
| --- | --- |
| [src/](./src/) | Presentation, business, and data layers |
| [resources/](./resources/) | Runtime resources, migration scripts, and the JPA descriptor template |
| [tests/](./tests/) | JUnit tests; future fixtures belong in `tests/resources/` |
| [buildSrc/](./buildSrc/) | Gradle task code that generates JPA registration metadata |
| [docs/](./docs/) | Contributor guides under `contributing/` and shared design documents under `design/` |

The [contributor guide](./CONTRIBUTING.md) is the entry point for development, architecture, persistence, and packaging guidance.

The [shared persistence design](./docs/design/shared-persistence-design.md) records the conceptual and logical models and traces them to the project requirements and UML inputs. The [Package A access design](./docs/design/package-a-access.md) documents the implemented authentication and customer-management integration.
