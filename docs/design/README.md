# System design

This folder explains the architecture, data model, and feature decisions behind the application. It complements the team's consolidated course UML and does not replace the required final diagrams.

| Design area | Purpose |
| --- | --- |
| [Architecture overview](./architecture.md) | System structure, layer responsibilities, dependencies, and shared architectural patterns |
| [Data model](./data-model.md) | Conceptual and relational models, integrity rules, and traceability to requirements |
| [Accounts and access](./features/accounts-and-access.md) | Registration, authentication, profiles, roles, permissions, and cross-feature contracts |
| [Flights, schedules, and administration](./features/flights.md) | Flight search, Strategy sorting, details, schedules, and admin flight/route/aircraft CRUD |
| [Booking and reservation management](./features/reservations.md) | Booking creation, modification, cancellation, seat availability, and revision history |
| [Monthly promotions](./features/monthly-promotions.md) | Monthly selection, presentation, receipt lifecycle, and future checkout boundary |
| [UML diagrams](./uml/README.md) | Home for editable, consolidated course diagrams and their exports |

Contributor instructions such as how to build, test, format, and package the application live in [Contributing](../../CONTRIBUTING.md). Seeded examples and migration history are reference material, linked from the [repository README](../../README.md#project-documentation).

---

[Documentation index](../README.md) · [Project README](../../README.md) · [Contributing](../../CONTRIBUTING.md)
