# Data model and persistence design

## Conceptual model

This model shows the information the application retains, independent of table columns and JPA mappings. On an edge from A to B, the label gives A's multiplicity followed by B's: `1` means exactly one, `0..1` optional one, `0..*` zero or more, and `1..*` one or more.

```mermaid
flowchart LR
  Account[User account and role]
  Profile[Customer profile]
  Staff[Staff identity]
  Airport[Airport]
  Route[Route]
  Airline[Airline]
  Aircraft[Aircraft]
  Flight[Flight occurrence]
  Reservation[Reservation]
  Revision[Reservation revision snapshot]
  Payment[Simulated payment attempt]
  Promotion[Promotion content]
  Airport[Airport reference]
  Selection[Monthly promotion selection]
  CustomerReceipt[Customer/month display receipt]
  LegacyReceipt[Legacy database/month display receipt]

  Account ---|"1 to 1"| Profile
  Account ---|"1 to 0..1"| Staff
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
  Promotion ---|"optional destination airport"| Airport
  Profile ---|"1 to 0..*"| CustomerReceipt
  Selection ---|"1 to 0..*"| CustomerReceipt
  Selection ---|"1 to 0..1 legacy receipt"| LegacyReceipt
```

- An account represents login identity and one assigned role. Each completed account has one required customer profile; staff accounts also have a staff identity. Both profiles link independently to the account, and the customer identity survives promotion.
- A flight is a dated occurrence with a carrier, route, aircraft, offered capacity, schedule, fare, and status—not a recurring timetable template.
- A reservation stores current booking state. A revision stores a committed snapshot of the itinerary, price, status, actor, and change time.
- Payment attempts are simulated records. A monthly selection and its display receipts are separate facts. V1's legacy receipt is database-wide; V4 tracks each customer's display separately for the shared monthly selection.

## Logical model

The ERD shows the current relations, keys, and foreign-key paths after V4. The [initial migration](../../resources/db/migration/V1__initial_persistence_schema.sql), [baseline migration](../../resources/db/migration/V2__seed_global_baseline_flight_data.sql), [profile/staff upgrade](../../resources/db/migration/V3__require_profiles_and_add_staff.sql), and [monthly promotions migration](../../resources/db/migration/V4__monthly_promotions.sql) define the complete columns and constraints.

```mermaid
erDiagram
  USER_ACCOUNT {
    INTEGER account_id PK
  }
  CUSTOMER_PROFILE {
    INTEGER customer_id PK
    INTEGER account_id UK, FK
  }
  STAFF_PROFILE {
    INTEGER account_id PK, FK
    TEXT employee_number UK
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
    TEXT coupon_code UK
    INTEGER discount_percent
    TEXT destination_airport_code FK
  }
  MONTHLY_PROMOTION_SELECTION {
    TEXT month_start PK
    INTEGER promotion_id FK
  }
  PROMOTION_DISPLAY_RECEIPT {
    TEXT month_start PK, FK
  }
  CUSTOMER_PROMOTION_DISPLAY_RECEIPT {
    TEXT month_start PK, FK
    INTEGER customer_id PK, FK
    TEXT displayed_at_utc
  }

  USER_ACCOUNT ||--|| CUSTOMER_PROFILE : required_profile
  USER_ACCOUNT ||--o| STAFF_PROFILE : staff_identity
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
  AIRPORT o|--o{ PROMOTION : destination_for
  MONTHLY_PROMOTION_SELECTION ||--o| PROMOTION_DISPLAY_RECEIPT : legacy_receipt
  MONTHLY_PROMOTION_SELECTION ||--o{ CUSTOMER_PROMOTION_DISPLAY_RECEIPT : displayed_as
  CUSTOMER_PROFILE ||--o{ CUSTOMER_PROMOTION_DISPLAY_RECEIPT : receives
```

| Relations | Persisted facts |
| --- | --- |
| `user_account`, `customer_profile`, `staff_profile` | Normalized login email, encoded credential verifier, assigned role/status, required linked customer details, optional staff identity with an immutable employee number |
| `airport`, `airline`, `route`, `aircraft` | Search/administration reference data, including airport time zones and aircraft capacity |
| `flight` | Dated occurrence, related carrier/route/aircraft, offered capacity, UTC schedule, fare and status |
| `reservation`, `reservation_revision` | Current booking and confirmation data; composite-key snapshots of price and itinerary |
| `payment_record` | Simulated attempt, idempotency key, amount/status/time, priced reservation revision |
| `promotion`, `monthly_promotion_selection`, display receipts | Reusable content with optional coupon metadata, one shared monthly selection, retained legacy receipt, and one idempotent display receipt per customer/month. Promotion destination codes reference the shared `airport` table. |

`payment_record` references its priced revision through `(reservation_id, priced_revision_no)`. Map that composite association once; do not create a second writable relationship on the reused `reservation_id`. The booking transaction inserts the initial reservation revision atomically with its reservation; the FK alone cannot require that a revision row exists.

## Requirements and UML traceability

| Source evidence | Design decision | Persistence result |
| --- | --- | --- |
| PRD login/roles: FR-7.1-01/02, FR-2.1-01/02; US-01/02/19; UC-01. The use-case diagram includes role identification in Login and includes Signup. | Login is an application use case; role is account data. Store a credential verifier, not the baseline class diagram's plaintext `password` attribute. | `user_account` stores normalized email, verifier, role, status, and version. SQL checks allowed role/status values and unique email. |
| Baseline class diagram: `AbstractUser` with Customer/FlightAgent/Administrator subclasses; Customer combines profile and feature operations; `UserStore` represents account access. | Use one account with an assigned role and associated customer/staff profiles. Use-case coordination and repository access belong in application/business interfaces, with JPA adapters in `data`. | `user_account`, `customer_profile`, and `staff_profile`; no table-per-role hierarchy and no login method on a persistence entity. |
| PRD customer management: FR-3.3-01/02/03; US-13/14/15; accepted account/access decisions. | Create account and customer profile together through self-registration or authorized staff assistance. Keep personal edits separate from credentials and role promotion. | `customer_profile` has a required unique FK to `user_account`; staff identities use the account ID as a shared PK/FK. |
| PRD flight search/administration: FR-3.1-01–04, FR-3.4-01–03; US-03–05/10–12/20. Baseline class diagram has Flight, FlightSchedule, Route, and Aircraft; Route carries airport strings. | Persist a concrete dated flight and normalize route endpoints into reusable Airport references; Airport is a relational refinement, not a baseline UML class. | `airport`, `airline`, `route`, `aircraft`, `flight`; schedule times and offered capacity belong to the flight occurrence. |
| PRD reservations/history: FR-3.2-01–05; US-06–09/21/22; reservation use cases. | Retain current reservations for booking history. Add lightweight snapshots so modifications do not erase prior price/itinerary; snapshots extend the basic history requirement. | `reservation` plus append-only `reservation_revision`; customer/flight FKs and restrictive deletion. |
| PRD payment simulation: FR-3.5-01; US-23; the supplied use-case diagram includes Simulated Payment. PRD UC-03 is blank; the course requires a payment state diagram, but none is present in the supplied artifacts. | Keep attempts as records tied to the revision they priced; do not imply the current state codes came from a supplied state diagram or model real payment credentials/settlement. | `payment_record` with attempt key, amount/status, composite priced-revision FK, and one-success-per-reservation index. |
| PRD FR-3.7-01–03, US-16–18, NFR-06; Term Project §3.7; | Use PRD identifiers for feature traceability and §3.7 as the instructor's assignment authority for first-day customer notification, random monthly selection on first application opening, and once-only display. | `promotion` and `monthly_promotion_selection` retain reusable content and one monthly choice. V4 adds `customer_promotion_display_receipt(month_start, customer_id)`; legacy V1 database-wide receipts remain for compatibility and do not suppress V4 customer deliveries. See the [monthly promotions design](./features/monthly-promotions.md). |
| Term project: standalone GUI, embedded database, three layers; UML/use-case traceability and clear separation of boundary, control, and entity responsibilities. | Relational tables model durable state, not every UML class or operation. Domain and application code remain independent of JPA; the use case owns cross-row work. | SQLite schema via Flyway, JPA mappings under `data`, business repository ports, transaction-scoped adapters. The ERD complements rather than replaces required course UML. |


## Physical conventions

| Concern | Implemented convention |
| --- | --- |
| Keys | SQLite `INTEGER PRIMARY KEY` / Java `Long` for generated IDs; natural text keys for airport code and month; `(reservation_id, revision_no)` for revisions. Staff identity reuses the account ID as its PK/FK. No gap-free ID assumption. |
| Integrity and history | Named FKs with restrictive deletes; row-level `CHECK`, `UNIQUE`, and partial unique rules; indexes follow lookup and FK paths. Retire referenced records instead of deleting history. |
| Enum and time storage | Stable uppercase enum text checked by SQL; fixed-width UTC text at millisecond precision; ISO local dates and airport timezone IDs. |
| Money | Integer minor units plus currency code; no floating-point amounts. |
| Concurrency | `@Version` detects stale row updates; it does not replace reservation revision numbers or capacity checks. |
| Schema lifecycle | Flyway owns durable schema changes; Hibernate `hbm2ddl.auto=none`. Applied migrations are append-only and change alongside JPA mappings. |
| Transactions | One use-case boundary shares one transaction-scoped entity manager across participating repositories. Application code enforces cross-row capacity rules; SQLite's single-writer behavior is not that rule. |

Exact column constraints, defaults, states, and indexes are defined in the migrations and corresponding entity mappings.

---

## Related documentation

[Documentation index](../README.md) · [Architecture overview](./architecture.md) · [Accounts and access](./features/accounts-and-access.md) · [Monthly promotions](./features/monthly-promotions.md) · [Demo data](../reference/demo-data.md) · [Migration catalogue](../../resources/db/migration/README.md) · [Persistence development](../contributing/persistence.md)
