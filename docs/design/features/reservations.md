# Package C — Booking and reservation management

This feature implements FR-3.2-01 through FR-3.2-05 and US-06, US-07, US-09, US-21 and US-22. The supplied PRD crosses out US-08, and the Package C instruction explicitly permits modification by flight agents only. This overrides the earlier staff inheritance rule for booking permissions; other feature permissions are unchanged.

## Integration with Package B (Avik's newer branch)

This implementation is based on `ENSF614-G17-FlightResvSys-avik-package-b.zip`, not the older main snapshot. The flight search service, sorting strategies, flight query adapter, search filters and detailed flight view are retained. Only a customer-specific booking callback and button are added to the existing `FlightsPanel`. The original two-argument constructor still works for other roles and existing tests. The button is enabled only when the selected row matches a checked, bookable `FlightDetails` result and no background operation is running. Search/refresh clears the selection and booking eligibility; stale detail responses cannot enable a different flight. After creation the current filters and sort order are retained while the results are refreshed.

Package B currently checks the **number of available seats**; the supplied branch does not have a numbered-seat selector, seat map or seat assignment table. This implementation lets customers reserve a passenger count against that available capacity; it does not assign seat numbers such as 12A. No new schema or simulated aircraft layout is introduced.

## Try the feature

Use JDK 21 and the existing Gradle wrapper from the project root. The first run needs internet for Gradle and dependencies. On Windows PowerShell:

```powershell
.\gradlew.bat spotlessApply
.\gradlew.bat build
.\gradlew.bat run
```

On macOS/Linux, use `./gradlew` instead. For an isolated demo database, optionally set `FLIGHT_RESV_DB_PATH` before running (see the main README). Do not delete an existing team database to test booking. The demo flights depart on December 15, 2026; booking and editing are deliberately blocked for departed flights. If demonstrating later, use a database with upcoming flights.

1. Sign in as `sam.rivera@flight-resv.test` / `Demo-Customer-02-2026!`.
2. In **Flights**, optionally search by origin, destination, departure date or airline and sort by price or departure time. Select an upcoming flight and check the Flight Details panel. Once its availability check succeeds, click **Book selected flight**, choose a passenger count, review the total, and press OK. The confirmation dialog shows the persisted reference and pending-payment status. **My Bookings** lists your new and existing reservations; **View history** shows each stored revision.
3. Log out and sign in as `taylor.brooks@flight-resv.test` / `Demo-Agent-2026!`. In **Reservations**, select the new pending-payment booking and click **Modify booking**. Choose another flight and/or change the passenger count. Verify the booking keeps its reference, total changes, and a modification revision appears.
4. Sign back in as Sam. In **My Bookings**, cancel the modified booking. The status becomes Cancelled and the seats are released. The history remains available. Refresh Flights to verify availability.
5. Sign in as `alex.chen@flight-resv.test` / `Demo-Admin-2026!` and check that the administrator has no booking-management tab or create button. A second customer cannot see or cancel Sam's bookings.

## Architecture and code walkthrough

The existing FlatLaf appearance, common frame, 12-pixel table padding, Swing tables and footer actions are reused. No new GUI framework or database dependency was added. Presentation callbacks use the existing `AccessTasks` worker for database operations; only Swing updates/dialogs run on the event-dispatch thread. Logout/session generation checks from the existing task runner remain in force.

| Layer | Package / file | Responsibility |
| --- | --- | --- |
| Presentation | `presentation.reservation.BookingDialog` | Select passengers/flight, display fare and total; collect confirmation input. |
| Presentation | `presentation.reservation.ReservationsPanel` | Render role-specific booking list, history and cancel/modify actions. |
| Application | `business.application.reservation.ReservationService` | Enforce exact roles, ownership, current quote, passenger count, availability, lifecycle and revision checks. |
| Domain | `business.domain.reservation.Reservation` and `ReservationRevision` | JPA-independent read models of current booking and historical revision. |
| Business port | `business.interfaces.reservation.ReservationRepository` | Define the booking queries/writes within one use-case transaction. |
| Data | `data.jpa.reservation.JpaReservationRepository` | Use existing JPA entities and flight query adapter, append immutable revisions, map data to domain read models. |
| Data | `data.jpa.entity.ReservationEntity#modifyBooking` | Change itinerary and passenger count/price in one revision (rather than two separate increments). |

Shared integration changes are limited to `AuthorizationPolicy`, `AccessNavigation`, `AccessFrame`, `FlightsPanel`, and the application launcher. The account/access design documentation and affected permission/navigation tests are aligned with the updated booking role rule. Login, customer management, promotions, search implementation, administration, migrations and payment processing remain owned by the original packages.

## Lifecycle and persistence decisions

- A customer can create a booking only against an upcoming, scheduled flight with enough seats. The service checks the latest stored fare and itinerary again before writing. Fare and totals use integer minor units. A UUID-derived booking reference and request key are stored; the existing UI task runner prevents overlapping submissions.
- `reservation` stores the current state. `reservation_revision` stores a snapshot on every committed creation, modification and cancellation. Existing reservation and revision tables are reused; no migration is needed. The same transaction writes the booking and its revision, so both succeed or both roll back. `@Version` protects the existing row and the visible revision number rejects stale edits.
- Pending and confirmed bookings hold seats. Cancellation is a status change, not a delete; existing flight availability queries exclude cancelled bookings. Moving a booking returns capacity to the old flight and consumes capacity on the replacement. Same-flight changes account for the booking's own allocated seats.
- Cancelled or departed bookings cannot be edited. History includes cancelled bookings. A customer can see only records linked to their account. Agents can view all customer reservations but cannot create or cancel bookings. Admins cannot manage bookings. Permissions are enforced even if a caller invokes the service without using the GUI.
- The application's single-user, single-worker execution model serializes feature writes. SQLite transaction failures or conflicts are surfaced using the existing persistence error mapping; no claim of multi-user server concurrency is made.

## Payment integration boundary (Package D)

There is a payment table and JPA entity but no payment application service or payment UI in the supplied repository. A new booking is therefore saved as `PENDING_PAYMENT`; its confirmation is a booking receipt, not proof of payment. Package D should use the stored reservation ID/current revision, total/currency, and owner when processing payment, reject cancelled or stale revisions, and append a `CONFIRMED` revision on successful payment in the same transaction. No real payment details are collected. Pending payment attempts on an older revision remain historical; they should not confirm an altered booking. Cancellation does not simulate a refund.

For confirmed bookings, an agent can make same-total/same-currency changes. Changes that would alter an already-paid total are rejected until payment adjustments are agreed with Package D (the existing schema permits only one successful payment per reservation). Pending bookings can change to any eligible flight and passenger count, including a different fare/currency. Coupon application is not included because no booking coupon redemption requirement or integrated payment pricing service is present; the existing monthly promotion feature is untouched.

## Testing and limitations

`tests/data/jpa/reservation/ReservationFlowTest.java` exercises the seeded real database with a fixed clock and a temporary file: booking, capacity, ownership, exact roles, same-flight edits, moves, stale revisions, cancellation, revision history and reopening the database. `tests/presentation/reservation/ReservationsPanelTest.java` checks role-specific actions, read-only tables, and the busy state. The new test in `tests/presentation/flight/FlightsPanelTest.java` verifies booking eligibility after flight detail checks, busy state, cancelled/full flights, stale detail responses, refresh and the absence of a booking button for other roles. Existing navigation and authorization tests are updated to reflect the role changes.

The delivery environment has JDK 21 but cannot resolve the Gradle or Maven download hosts. All business and Swing source classes except the external-dependency application launcher were compiled with `javac`; the full Gradle build, Hibernate integration tests, FlatLaf visual launch and pinned Spotless formatter require local verification. Run `spotlessApply` followed by `build` and `run` as above before merging or submitting. No executable/JAR is claimed in this package.

Additional checks performed in the delivery environment: a dependency-free Java smoke harness passed against the actual compiled reservation service with a fake repository and headless Swing components (creation, insufficient seats, cross-customer denial, role restrictions, same-flight resizing, flight change, stale revision, cancellation, UI action visibility, and the new Package B booking-button eligibility checks). All four unmodified SQL migration scripts also executed successfully against an in-memory Python SQLite database, yielding three seeded reservations, five revision rows and no foreign-key violations. These checks do not replace the unrun JPA integration suite.
