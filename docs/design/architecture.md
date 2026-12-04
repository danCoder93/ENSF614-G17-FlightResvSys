# Application architecture

## System shape

The Flight Reservation System is a standalone, single-user desktop application. Swing presents the interface, business code owns use cases and domain rules, and local SQLite persistence is accessed through Hibernate/JPA and Flyway. There is no application server or remote service tier.

```mermaid
flowchart TB
  User[Customer or staff user]
  subgraph App[Flight Reservation System]
    subgraph Presentation[Presentation layer]
      Views[Swing views and event wiring]
      Composition[Application launcher and composition root]
    end
    subgraph Business[Business layer]
      UseCases[Application services and use cases]
      Domain[Domain models and policies]
      Ports[Repository and transaction interfaces]
    end
    subgraph Data[Data layer]
      Adapters[JPA repositories and mappings]
      Migrations[Flyway SQL migrations]
      Db[(Local SQLite database)]
    end
  end
  User --> Views
  Views --> UseCases
  Composition --> UseCases
  Composition -. creates concrete adapters .-> Adapters
  UseCases --> Domain
  UseCases --> Ports
  Ports --> Domain
  Adapters -. implements .-> Ports
  Adapters --> Domain
  Adapters --> Db
  Migrations --> Db
```

## Layer responsibilities

| Layer | Owns | Avoids |
| --- | --- | --- |
| Presentation | Swing screens, event dispatch, navigation, and interaction feedback | SQL, persistence entities, and business authorization as a UI-only check |
| Business | Use-case coordination, domain rules, permission checks, and persistence ports | Swing, JDBC, JPA annotations, and adapter-specific details |
| Data | SQLite/JPA mappings, query adapters, converters, Flyway migrations, and transaction implementation | Deciding feature policy or returning persistence objects beyond the adapter boundary |

The source layout mirrors the layers: `src/presentation/`, `src/business/`, and `src/data/`. The dependency rule is inward: the business layer defines the interfaces that data adapters implement. [FlightReservationApplication](../../src/presentation/FlightReservationApplication.java) is the composition root that wires services to concrete adapters.

## Patterns used

| Pattern | Application of the pattern | Reason |
| --- | --- | --- |
| Layered architecture | Presentation, business, and data responsibilities remain distinct | Matches the desktop assignment structure and keeps UI/persistence details out of business rules |
| Ports and adapters | Business-owned repository and service interfaces are implemented by data adapters | Business use cases can be tested without depending on SQLite or JPA |
| Composition root | The launcher creates and connects shared infrastructure and feature services | Concrete wiring stays at the application boundary instead of spreading through use cases |
| Transaction boundary / unit of work | One use case shares a transaction-scoped persistence context across its participating repositories | Related writes commit or roll back together without repositories owning transactions |
| Materialized domain/read models | Adapters map entities to domain objects or immutable read data | Persistence entities and lazy proxies do not escape the data layer |
| EDT plus background work | Swing updates run on the event-dispatch thread; blocking persistence work runs on workers | Keeps the desktop interface responsive while preserving Swing thread safety |

These patterns describe the current implementation. See the [design index](./README.md) for feature behavior and the [code organization guide](../contributing/code-organization.md) for source placement and conventions.

---

## Related documentation

[Documentation index](../README.md) · [Data model](./data-model.md) · [Code organization](../contributing/code-organization.md) · [Accounts and access](./features/accounts-and-access.md) · [Monthly promotions](./features/monthly-promotions.md)
