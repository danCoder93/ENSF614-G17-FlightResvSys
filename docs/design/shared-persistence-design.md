# Shared Persistence Design

## Conceptual model

This model shows the information the application retains, independent of table columns and JPA mappings. On an edge from A to B, the label gives A's multiplicity followed by B's: `1` means exactly one, `0..1` optional one, `0..*` zero or more, and `1..*` one or more.

```mermaid
flowchart LR
  Account[User account and role]
  Profile[Customer profile]
  Airport[Airport]
  Route[Route]
  Airline[Airline]
  Aircraft[Aircraft]
  Flight[Flight occurrence]
  Reservation[Reservation]
  Revision[Reservation revision snapshot]
  Payment[Simulated payment attempt]
  Promotion[Promotion content]
  Selection[Monthly promotion selection]
  Receipt[Display acknowledgement]

  Account ---|"0..1 to 0..1: optional link"| Profile
  Profile ---|"1 to 0..*"| Reservation
  Airport ---|"1 to 0..*: origin"| Route
  Airport ---|"1 to 0..*: destination"| Route
  Airline ---|"1 to 0..*"| Flight
  Route ---|"1 to 0..*"| Flight
  Aircraft ---|"1 to 0..*"| Flight
  Flight ---|"1 to 0..*"| Reservation
  Reservation ---|"1 to 1..*: history"| Revision
  Reservation ---|"1 to 0..*"| Payment
  Account ---|"0..1 actor to 0..* changes"| Revision
  Promotion ---|"1 to 0..* months"| Selection
  Selection ---|"1 to 0..1 receipt"| Receipt
```

- An account represents login identity and one assigned role. A customer profile stores contact details separately and can exist before an account is linked.
- A flight is a dated occurrence with a carrier, route, aircraft, offered capacity, schedule, fare, and status—not a recurring timetable template.
- A reservation stores current booking state. A revision stores a committed snapshot of the itinerary, price, status, actor, and change time.
- Payment attempts are simulated records. A monthly selection and its acknowledgement are separate facts; V1 stores one of each per database/month.

## Logical model

The ERD shows V1 relations, keys, and foreign-key paths. The [migration](../../resources/db/migration/V1__initial_persistence_schema.sql) defines the complete columns and constraints.

```mermaid
erDiagram
  USER_ACCOUNT {
    INTEGER account_id PK
  }
  CUSTOMER_PROFILE {
    INTEGER customer_id PK
    INTEGER account_id FK
  }
  AIRPORT {
    TEXT airport_code PK
  }
  AIRLINE {
    INTEGER airline_id PK
  }
  ROUTE {
    INTEGER route_id PK
    TEXT origin_airport_code FK
    TEXT destination_airport_code FK
  }
  AIRCRAFT {
    INTEGER aircraft_id PK
  }
  FLIGHT {
    INTEGER flight_id PK
    INTEGER airline_id FK
    INTEGER route_id FK
    INTEGER aircraft_id FK
  }
  RESERVATION {
    INTEGER reservation_id PK
    INTEGER customer_id FK
    INTEGER flight_id FK
  }
  RESERVATION_REVISION {
    INTEGER reservation_id PK, FK
    INTEGER revision_no PK
    INTEGER flight_id FK
    INTEGER changed_by_account_id FK
  }
  PAYMENT_RECORD {
    INTEGER payment_id PK
    INTEGER reservation_id FK
    INTEGER priced_revision_no FK
  }
  PROMOTION {
    INTEGER promotion_id PK
  }
  MONTHLY_PROMOTION_SELECTION {
    TEXT month_start PK
    INTEGER promotion_id FK
  }
  PROMOTION_DISPLAY_RECEIPT {
    TEXT month_start PK, FK
  }

  USER_ACCOUNT o|--o| CUSTOMER_PROFILE : optional_profile_link
  CUSTOMER_PROFILE ||--o{ RESERVATION : owns
  AIRPORT ||--o{ ROUTE : origin
  AIRPORT ||--o{ ROUTE : destination
  AIRLINE ||--o{ FLIGHT : operates
  ROUTE ||--o{ FLIGHT : describes
  AIRCRAFT ||--o{ FLIGHT : assigned_to
  FLIGHT ||--o{ RESERVATION : booked_for
  RESERVATION ||--o{ RESERVATION_REVISION : history
  FLIGHT ||--o{ RESERVATION_REVISION : captured_flight
  USER_ACCOUNT o|--o{ RESERVATION_REVISION : optional_actor
  RESERVATION_REVISION ||--o{ PAYMENT_RECORD : priced_attempts
  PROMOTION ||--o{ MONTHLY_PROMOTION_SELECTION : selected_as
  MONTHLY_PROMOTION_SELECTION ||--o| PROMOTION_DISPLAY_RECEIPT : acknowledged
```

| Relations | Persisted facts |
| --- | --- |
| `user_account`, `customer_profile` | Normalized login email, encoded credential verifier, assigned role/status, profile contact data, optional unique account link |
| `airport`, `airline`, `route`, `aircraft` | Search/administration reference data, including airport time zones and aircraft capacity |
| `flight` | Dated occurrence, related carrier/route/aircraft, offered capacity, UTC schedule, fare and status |
| `reservation`, `reservation_revision` | Current booking and confirmation data; composite-key snapshots of price and itinerary |
| `payment_record` | Simulated attempt, idempotency key, amount/status/time, priced reservation revision |
| `promotion`, `monthly_promotion_selection`, `promotion_display_receipt` | Reusable content, monthly selection, separate acknowledgement |

`payment_record` references its priced revision through `(reservation_id, priced_revision_no)`. Map that composite association once; do not create a second writable relationship on the reused `reservation_id`. The booking transaction inserts the initial reservation revision atomically with its reservation; the FK alone cannot require that a revision row exists.

## Requirements and UML traceability

| Source evidence | Design decision | Persistence result |
| --- | --- | --- |
| PRD login/roles: FR-7.1-01/02, FR-2.1-01/02; US-01/02/19; UC-01. The use-case diagram includes role identification in Login and includes Signup. | Login is an application use case; role is account data. Store a credential verifier, not the baseline class diagram's plaintext `password` attribute. | `user_account` stores normalized email, verifier, role, status, and version. SQL checks allowed role/status values and unique email. |
| Baseline class diagram: `AbstractUser` with Customer/FlightAgent/Administrator subclasses; Customer combines profile and feature operations; `UserStore` represents account access. | Use one account with an assigned role; keep customer profile data separate. Use-case coordination and repository access belong in application/business interfaces, with JPA adapters in `data`. | `user_account` and `customer_profile`; no table-per-role hierarchy and no login method on a persistence entity. |
| PRD customer management: FR-3.3-01/02/03; US-13/14/15. | Agent-managed customer details have a distinct lifecycle from login credentials. | `customer_profile` with an optional unique FK to `user_account`. |
| PRD flight search/administration: FR-3.1-01–04, FR-3.4-01–03; US-03–05/10–12/20. Baseline class diagram has Flight, FlightSchedule, Route, and Aircraft; Route carries airport strings. | Persist a concrete dated flight and normalize route endpoints into reusable Airport references; Airport is a relational refinement, not a baseline UML class. | `airport`, `airline`, `route`, `aircraft`, `flight`; schedule times and offered capacity belong to the flight occurrence. |
| PRD reservations/history: FR-3.2-01–05; US-06–09/21/22; reservation use cases. | Retain current reservations for booking history. Add lightweight snapshots so modifications do not erase prior price/itinerary; snapshots extend the basic history requirement. | `reservation` plus append-only `reservation_revision`; customer/flight FKs and restrictive deletion. |
| PRD payment simulation: FR-3.5-01; US-23; the supplied use-case diagram includes Simulated Payment. PRD UC-03 is blank; the course requires a payment state diagram, but none is present in the supplied artifacts. | Keep attempts as records tied to the revision they priced; do not imply the current state codes came from a supplied state diagram or model real payment credentials/settlement. | `payment_record` with attempt key, amount/status, composite priced-revision FK, and one-success-per-reservation index. |
| PRD promotions: FR-3.7-01–03; US-16–18; NFR-06; promotion use cases absent from the baseline class diagram. | Separate reusable content, monthly choice, and display acknowledgement. | `promotion`, `monthly_promotion_selection`, and `promotion_display_receipt`; V1 scope is one selection and receipt per database/month. |
| Term project: standalone GUI, embedded database, three layers; UML/use-case traceability and clear separation of boundary, control, and entity responsibilities. | Relational tables model durable state, not every UML class or operation. Domain and application code remain independent of JPA; the use case owns cross-row work. | SQLite schema via Flyway, JPA mappings under `data`, business repository ports, transaction-scoped adapters. The ERD complements rather than replaces required course UML. |
| Project Breakdown assigns database connectivity to D; this task was assigned to Package A by its owner as the shared lowest-layer foundation. | Keep shared infrastructure distinct from feature ownership; D retains payment-feature work, while affected package owners review their mappings. | Shared V1 tables and persistence conventions; feature behavior remains in the owning packages. |

## Physical conventions in V1

| Concern | Implemented convention |
| --- | --- |
| Keys | SQLite `INTEGER PRIMARY KEY` / Java `Long` for generated IDs; natural text keys for airport code and month; `(reservation_id, revision_no)` for revisions. No gap-free ID assumption. |
| Integrity and history | Named FKs with restrictive deletes; row-level `CHECK`, `UNIQUE`, and partial unique rules; indexes follow lookup and FK paths. Retire referenced records instead of deleting history. |
| Enum and time storage | Stable uppercase enum text checked by SQL; fixed-width UTC text at millisecond precision; ISO local dates and airport timezone IDs. |
| Money | Integer minor units plus currency code; no floating-point amounts. |
| Concurrency | `@Version` detects stale row updates; it does not replace reservation revision numbers or capacity checks. |
| Schema lifecycle | Flyway owns durable schema changes; Hibernate `hbm2ddl.auto=none`. Applied migrations are append-only and change alongside JPA mappings. |
| Transactions | One use-case boundary shares one transaction-scoped entity manager across participating repositories. Application code enforces cross-row capacity rules; SQLite's single-writer behavior is not that rule. |

Exact column constraints, defaults, states, and indexes are defined in V1 and the corresponding entity mappings, avoiding a second prose copy of the schema.
