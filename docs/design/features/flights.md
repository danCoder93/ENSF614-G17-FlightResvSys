# Flight search, schedules, and administration

The application lets signed-in users find scheduled flights and check seat availability. Staff can view the full timetable, and system administrators can manage flights, routes, and aircraft.

## Roles and permissions

The business layer enforces these permissions using the current session and the shared [authorization policy](./accounts-and-access.md#roles-and-permissions).

| Capability | Permission | Allowed roles |
| --- | --- | --- |
| Search scheduled flights and sort results | `SEARCH_FLIGHTS` | Customer, Flight Agent, System Administrator |
| View full flight details and seat availability | `VIEW_FLIGHT_DETAILS` | Customer, Flight Agent, System Administrator |
| View full timetable across all flight statuses | `VIEW_SCHEDULES` | Flight Agent, System Administrator |
| Add, update, and remove outdated flights | `MANAGE_FLIGHTS` | System Administrator |
| Reschedule flight departure/arrival times | `MANAGE_SCHEDULES` | System Administrator |
| View, add, update, and retire/reactivate routes | `MANAGE_ROUTES` | System Administrator |
| View, add, update, and retire/reactivate aircraft | `MANAGE_AIRCRAFT` | System Administrator |

## Finding and viewing flights

In **Flights**, filter scheduled flights by origin, destination, departure date (`YYYY-MM-DD`), or airline. An exact airport or airline code (such as `YVR` or `AC`) takes precedence over a case-insensitive partial name match. The departure date is interpreted in the origin airport's local time zone.

Use **Sort by** to order results by **Departure time** or **Price**. Price sorting compares fare amounts as displayed, without converting between currencies.

Selecting a flight loads its itinerary, aircraft, distance, duration, fare, status, and current seat availability. Full flights are flagged. Search uses the stored `SCHEDULED` status, so a past flight can still appear and enable **Book selected flight** if it has seats. The [reservation workflow](./reservations.md#booking-workflow) rejects past departures and rechecks fare, itinerary, and capacity before saving.

## Viewing the staff timetable

**Schedules** shows flights across all statuses. It shares the search filters and adds a status filter. The timetable shows local departure and arrival times, aircraft, status, and booked seats versus capacity.

## Managing flights, routes, and aircraft

**Manage Flights** has three tabs:

- **Flights:** New flights require an active airline, route, and aircraft. A flight is unique by airline, flight number, and UTC departure time. The form stores departure and arrival times in UTC after interpreting each in its airport's time zone. Admins can edit aircraft, status, fare, seat capacity, and schedule; optimistic version checks reject stale edits. Seat capacity must be positive, fit the aircraft, and cover seats already booked. Flights past departure or no longer scheduled can be deleted only if neither a reservation nor a historical revision references them.
- **Routes:** Add directional routes between distinct airports, edit the optional distance, and retire or reactivate routes. Retiring a route prevents new flights from using it without removing existing flights.
- **Aircraft:** Add or edit model, optional unique registration, and capacity; retire or reactivate aircraft. Capacity cannot drop below the seat capacity of any scheduled flight assigned to that aircraft.

When a flight's departure or arrival time changes, the application saves a `MODIFIED` revision for every active reservation on that flight in the same transaction as the schedule update. This keeps the new itinerary and its history consistent.

The assigned route is chosen when creating a flight and is read-only when editing it. Changing a flight's status does not cancel its reservations; [payment](./reservations.md#payment) is blocked if the flight is no longer scheduled.

## Implementation references

[FlightSearchService](../../../src/business/application/flight/FlightSearchService.java) uses the Strategy pattern to delegate sorting to the selected [FlightSortStrategy](../../../src/business/domain/flight/FlightSortStrategy.java). [JpaFlightQueryRepository](../../../src/data/jpa/flight/JpaFlightQueryRepository.java) handles search, timetables, and seat counts.

[FlightAdminService](../../../src/business/application/flight/FlightAdminService.java) coordinates permission checks and writes. [JpaFlightAdminRepository](../../../src/data/jpa/flight/JpaFlightAdminRepository.java) persists admin changes and reschedule revisions.

For representative coverage, see [JpaFlightQueryRepositoryTest](../../../tests/data/jpa/flight/JpaFlightQueryRepositoryTest.java) and [FlightAdminFlowTest](../../../tests/data/jpa/flight/FlightAdminFlowTest.java).

---

## Related documentation

[Documentation index](../../README.md) · [Architecture overview](../architecture.md) · [Data model](../data-model.md) · [Accounts and access](./accounts-and-access.md) · [Booking and reservation management](./reservations.md) · [Demo data](../../reference/demo-data.md)
