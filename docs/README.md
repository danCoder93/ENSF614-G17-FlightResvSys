# Project documentation

Use this index to move between project instructions, system design, feature behavior, and reference material. Each document links back here and to the pages most relevant to its topic. Planning notes under `notes/` are intentionally outside this maintained documentation index.

## Start here

| Document | Use it for |
| --- | --- |
| [Project README](../README.md) | Application overview, quick start, local database, and demo login |
| [Contributing](../CONTRIBUTING.md) | Development workflow and contributor-facing guides |
| [System design](./design/README.md) | Architecture, data model, feature designs, and UML guidance |

## Contributing guides

| Document | Use it for |
| --- | --- |
| [Development workflow](./contributing/workflow.md) | Build, test, format, and run commands |
| [Code organization and conventions](./contributing/code-organization.md) | Source layout, dependency direction, Java style, and Swing threading |
| [Persistence development](./contributing/persistence.md) | Flyway, JPA mappings, transactions, and persistence checks |
| [Domain-to-persistence mapping example](./contributing/domain-to-persistence-mapping.md) | Concrete login/registration flow through application, ports, adapters, and tables |
| [Dependencies and packaging](./contributing/packaging.md) | Dependency locks, generated files, and application distributions |

## System and feature design

| Document | Use it for |
| --- | --- |
| [Architecture overview](./design/architecture.md) | Layers, dependencies, and patterns used in the application |
| [Data model and persistence design](./design/data-model.md) | Conceptual model, ERD, integrity rules, and requirement traceability |
| [Accounts and access](./design/features/accounts-and-access.md) | Accounts, profiles, sessions, roles, permissions, and integration decisions |
| [Flights, schedules, and administration](./design/features/flights.md) | Flight search, Strategy sorting, details, staff schedules, and admin flight/route/aircraft management |
| [Booking and reservation management](./design/features/reservations.md) | Booking creation, modification, cancellation, seat availability, and revision history |
| [Monthly promotions](./design/features/monthly-promotions.md) | Shared selection, customer delivery, receipt lifecycle, and checkout boundary |
| [UML diagrams](./design/uml/README.md) | Location and conventions for consolidated editable diagrams and exports |

## Reference

| Document | Use it for |
| --- | --- |
| [Demo data and scenarios](./reference/demo-data.md) | Seeded accounts, schedules, bookings, and dataset limitations |
| [Database migration catalogue](../resources/db/migration/README.md) | Versioned schema/data changes and compatibility notes |

---

[Project README](../README.md) · [Contributing](../CONTRIBUTING.md)
