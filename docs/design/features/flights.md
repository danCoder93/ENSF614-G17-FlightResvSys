# Flight search, viewing, schedules, and administration

This feature design documents Package B: flight search and sorting, flight details and live seat-availability checks, staff flight schedules, and administrator management of flights, routes, and aircraft. See [accounts and access](./accounts-and-access.md) for authentication and shared authorization rules, [booking and reservation management](./reservations.md) for reservation workflows, and the [data model](../data-model.md#logical-model) for entity relationships.

## Roles and permissions

All flight operations enforce role-based access in the business layer via [AuthorizationPolicy](../../../src/business/domain/access/AuthorizationPolicy.java) and [CurrentSession](../../../src/business/interfaces/access/CurrentSession.java):

| Capability | Permission | Allowed roles |
| --- | --- | --- |
| Search scheduled flights and sort results | `SEARCH_FLIGHTS` | Customer, Flight Agent, System Administrator |
| View full flight details and seat availability | `VIEW_FLIGHT_DETAILS` | Customer, Flight Agent, System Administrator |
| View full timetable across all flight statuses | `VIEW_SCHEDULES` | Flight Agent, System Administrator |
| Add, update, and remove outdated flights | `MANAGE_FLIGHTS` | System Administrator |
| Reschedule flight departure/arrival times | `MANAGE_SCHEDULES` | System Administrator |
| View, add, update, and retire/reactivate routes | `MANAGE_ROUTES` | System Administrator |
| View, add, update, and retire/reactivate aircraft | `MANAGE_AIRCRAFT` | System Administrator |

## Flight search, sorting, and details (FR 3.1 / UC-02)

1. In **Flights**, users can filter scheduled flights by optional **Origin**, **Destination**, **Departure date** (`YYYY-MM-DD`), and **Airline**.
   - Origin, destination, and airline inputs match exact IATA codes (`YVR`, `HAN`, `AC`) without substring collisions against other names, or fall back to case-insensitive airport/airline name search (`Vancouver`, `Air Canada`) with SQL wildcard escaping.
   - Departure date matching uses each flight's **origin airport local time zone** (`ZoneId`), pre-narrowed by a UTC window in JPQL.
2. Users sort results via the **Sort by** dropdown (**Departure time** or **Price**), implemented with the **Strategy pattern**:
   - `FlightSortStrategy` (Strategy interface)
   - `DepartureTimeSortStrategy` and `PriceSortStrategy` (Concrete Strategies; `PriceSortStrategy` normalizes minor units by currency fraction digits)
   - `FlightSearchService` (Strategy Context)
3. Selecting a flight loads full details (`FlightDetails`): aircraft model and optional registration, route distance, flight duration, local departure/arrival times, fare, flight status, and live seat availability (`seatCapacity - bookedSeats` from non-cancelled reservations).
   - Bookable flights (`SCHEDULED` with `availableSeats > 0`) display a confirmation banner and enable Package C's **Book selected flight** button for customers.
   - Full flights (`0` seats left) display a warning banner and prompt the user to choose another flight.

## Flight schedules timetable (FR-3.1-04)

In **Schedules** (Flight Agent and System Administrator only), staff view flights across **all** statuses (`Scheduled`, `Cancelled`, `Departed`, `Completed`) with Origin, Destination, Date, Airline, and Status filters, showing local departure/arrival times, aircraft, status, and `Booked / Capacity` counts.

## Administrator flight, route, and aircraft management (FR 3.4 & §2.1)

In **Manage Flights** (System Administrator only), management is organized into three sub-tabs hosted by [FlightAdminPanel](../../../src/presentation/flight/FlightAdminPanel.java):

- **Flights (`ManageFlightsPanel`):**
  - **Add flight (`AddFlightDialog`):** Selects an active airline, active route, and active aircraft; converts local origin/destination timestamps (`YYYY-MM-DD HH:MM`) to UTC; converts decimal fares to integer minor units; enforces `1 <= seatCapacity <= aircraft.capacity()` and uniqueness of `(airline, flightNumber, departureAtUtc)`.
  - **Edit / Reschedule (`EditFlightDialog`):** Updates aircraft, status, fare/currency, seat capacity (`bookedSeats <= seatCapacity <= aircraft.capacity()`), or departure/arrival times with optimistic `expectedVersion` checks.
    - **Package C integration:** When a flight's departure or arrival time changes, `JpaFlightAdminRepository` calls `reservation.recordFlightItineraryChange()` and persists a new `ReservationRevisionEntity` (`MODIFIED`) snapshot for every active reservation on that flight in the **same transaction**, keeping **My Bookings**, **Reservations**, and **View history** synchronized.
  - **Remove outdated flight:** Deletes flights that are past departure or non-scheduled (`CANCELLED`, `DEPARTED`, `COMPLETED`) only when neither `reservation` nor `reservation_revision` references the flight. Flights with booking history are protected with a clear explanation rather than hitting SQLite's restrictive foreign keys.
- **Routes (`ManageRoutesPanel`, `RouteDialog`):** View all routes, add a directional route between two distinct seeded airports with optional distance (km), edit distance, and retire or reactivate routes. Retired routes cannot be used for new flights while existing flights remain intact.
- **Aircraft (`ManageAircraftPanel`, `AircraftDialog`):** View all aircraft, add aircraft (model, optional unique registration code, capacity), edit details (preventing capacity reduction below any existing scheduled flight's seat capacity), and retire or reactivate aircraft.

## Layer and pattern mapping

| Layer | Key types | Responsibility |
| --- | --- | --- |
| Presentation | [FlightsPanel](../../../src/presentation/flight/FlightsPanel.java), [FlightSchedulesPanel](../../../src/presentation/flight/FlightSchedulesPanel.java), [FlightAdminPanel](../../../src/presentation/flight/FlightAdminPanel.java), [ManageFlightsPanel](../../../src/presentation/flight/ManageFlightsPanel.java), [ManageRoutesPanel](../../../src/presentation/flight/ManageRoutesPanel.java), [ManageAircraftPanel](../../../src/presentation/flight/ManageAircraftPanel.java), dialogs | Swing screens, local-time/currency formatting, inline validation, EDT updates via `AccessTasks` |
| Business (application) | [FlightSearchService](../../../src/business/application/flight/FlightSearchService.java), [FlightAdminService](../../../src/business/application/flight/FlightAdminService.java) | Use-case coordination, permission checks, Strategy Context, transaction boundaries |
| Business (domain) | `FlightSummary`, `FlightDetails`, `FlightSearchCriteria`, `FlightSortStrategy` (`DepartureTimeSortStrategy`, `PriceSortStrategy`), `FlightCreateCommand`, `FlightUpdateCommand`, route/aircraft options and commands | Pure domain records, sorting strategies, and validation rules |
| Business (interfaces) | [FlightQueryRepository](../../../src/business/interfaces/flight/FlightQueryRepository.java), [FlightAdminRepository](../../../src/business/interfaces/flight/FlightAdminRepository.java), [FlightRepositoryScope](../../../src/business/interfaces/flight/FlightRepositoryScope.java) | Adapter Target interfaces for read/write persistence |
| Data (adapters) | [JpaFlightQueryRepository](../../../src/data/jpa/flight/JpaFlightQueryRepository.java), [JpaFlightAdminRepository](../../../src/data/jpa/flight/JpaFlightAdminRepository.java), [JpaFlightRepositoryScope](../../../src/data/jpa/flight/JpaFlightRepositoryScope.java) | JPA Adapters mapping entities to domain models and appending reservation snapshots on reschedule |

## Tests

- Domain unit tests: `FlightSummaryTest`, `FlightDetailsTest`, `FlightSearchCriteriaTest`, `FlightSortStrategyTest`, `FlightCreateCommandTest`, `FlightUpdateCommandTest`.
- Service unit tests: `FlightSearchServiceTest`, `FlightAdminServiceTest`.
- SQLite/JPA integration & end-to-end flow tests: `JpaFlightQueryRepositoryTest`, `JpaFlightAdminRepositoryTest`, and [FlightAdminFlowTest](../../../tests/data/jpa/flight/FlightAdminFlowTest.java).
- Swing UI tests: `FlightsPanelTest`, `FlightSchedulesPanelTest`, `ManageFlightsPanelTest`, and `FlightAdminSubPanelsTest`.

---

## Related documentation

[Documentation index](../../README.md) · [Architecture overview](../architecture.md) · [Data model](../data-model.md) · [Accounts and access](./accounts-and-access.md) · [Booking and reservation management](./reservations.md) · [Demo data](../../reference/demo-data.md)
