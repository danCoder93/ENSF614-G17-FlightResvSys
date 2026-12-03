# Booking and reservation management

This feature design explains booking creation, modification, cancellation, seat availability, and reservation history. See [accounts and access](./accounts-and-access.md) for authentication and shared authorization rules, and the [data model](../data-model.md#logical-model) for entity relationships.

## Start the application and sign in

See the [README](../../../README.md#quick-start) for launch instructions and database configuration, and [Demo data](../../reference/demo-data.md#demo-accounts-and-booking-scenarios) for accounts and sample bookings. The demonstration flights depart on December 15, 2026; booking and modification require an upcoming flight.

## Roles and permissions

Reservation operations follow the [roles and permissions defined in Accounts and access](./accounts-and-access.md#roles-and-permissions).

## Booking workflow

1. In **Flights**, search for an upcoming flight and select it to load its details and seat availability. **Book selected flight** becomes available after the selected flight's details show a scheduled flight with seats available and no background operation is running.
2. Choose a passenger count, review the fare per passenger and total, and select **Create booking**. The service rechecks the stored fare, itinerary, departure time, and available seats before saving.
3. The application shows a booking reference and `PENDING_PAYMENT` status. The reference stays with the booking through later changes.
4. Open **My Bookings** to view reservations and use **View history** to inspect their saved revisions, including cancelled bookings.

Searching or refreshing clears the flight selection and requires another detail check before booking. After creation, the flight list refreshes with the current filters and sort order.

## Modification and cancellation

In **Reservations**, a Flight Agent selects a booking and chooses **Modify booking**. The agent can select another upcoming, scheduled flight or change the passenger count, then select **Save changes**. The service checks capacity and recalculates the total using the selected flight's current fare. A change must alter the flight or passenger count.

In **My Bookings**, a customer selects a booking and chooses **Cancel booking**, then confirms the cancellation. The booking remains in the list with a `CANCELLED` status and its history is retained.

Cancelled bookings and bookings whose departure time has passed cannot be modified or cancelled. Changes also carry the displayed revision number; an outdated revision is rejected so that it cannot overwrite a newer change. Restrictions on changing paid bookings are described below.

## Seat availability and reservation history

Bookings reserve a passenger count against flight capacity. The application does not assign numbered seats or provide a seat map. Pending and confirmed bookings hold seats; cancelled bookings do not. Moving a booking releases seats on the original flight and consumes seats on the replacement. A change on the same flight includes the booking's existing seats when calculating available capacity.

The `reservation` table holds current booking state. The `reservation_revision` table stores an immutable snapshot after each creation, modification, and cancellation, including the itinerary, passenger count, total, currency, and status. The booking and its revision are saved in one transaction, so both succeed or both roll back. Historical itineraries are read from these snapshots.

JPA optimistic versions detect conflicting row updates, alongside the displayed revision check. The desktop application's shared worker serializes submitted reservation operations; database conflicts are reported through the common persistence error handling. See the [persistence development guide](../../contributing/persistence.md) for transaction and migration conventions.

## Payment behavior and current limitations

New bookings remain `PENDING_PAYMENT`. The application has payment storage but no payment service or payment screen. A booking receipt confirms the reservation; it does not confirm payment. Cancellation does not issue a refund.

Pending bookings can change to another eligible flight or passenger count, including a different fare or currency. Confirmed bookings can change only when the total and currency stay the same. Payment adjustments are not supported, and the schema permits only one successful payment per reservation. Monetary amounts use integer minor units with a currency code.

A future payment operation must validate ownership, current revision, total, currency, and cancellation state. Successful payment must confirm the booking and append a matching history revision in the same transaction. A pending payment attempt for an older revision must not confirm a changed booking.

Coupon redemption is not implemented. See [monthly promotions](./monthly-promotions.md#promotional-content-and-future-discounts) for promotional content and the boundary with future discounts.

## Implementation references

| Layer | Component | Responsibility |
| --- | --- | --- |
| Presentation | [BookingDialog](../../../src/presentation/reservation/BookingDialog.java) and [ReservationsPanel](../../../src/presentation/reservation/ReservationsPanel.java) | Collect booking choices and display reservations and history. |
| Application | [ReservationService](../../../src/business/application/reservation/ReservationService.java) | Enforce authorization, booking rules, current quotes, and capacity. |
| Domain | [Reservation](../../../src/business/domain/reservation/Reservation.java) and [ReservationRevision](../../../src/business/domain/reservation/ReservationRevision.java) | Represent current bookings and historical snapshots without persistence dependencies. |
| Business interface | [ReservationRepository](../../../src/business/interfaces/reservation/ReservationRepository.java) | Define reservation queries and writes within a transaction. |
| Data | [JpaReservationRepository](../../../src/data/jpa/reservation/JpaReservationRepository.java) | Persist bookings and revisions and map them to domain views. |
| Persistence entity | [ReservationEntity](../../../src/data/jpa/entity/ReservationEntity.java) | Update flight, passenger count, and price together in one modification revision. |

[AccessFrame](../../../src/presentation/access/AccessFrame.java) connects the views to the services through [AccessTasks](../../../src/presentation/access/AccessTasks.java). Database work runs in the background; Swing updates run on the event-dispatch thread. Session-generation checks suppress results from an ended session.

[ReservationFlowTest](../../../tests/data/jpa/reservation/ReservationFlowTest.java) covers booking changes, capacity, authorization, revision history, and persistence across database reopening. [ReservationsPanelTest](../../../tests/presentation/reservation/ReservationsPanelTest.java) and [FlightsPanelTest](../../../tests/presentation/flight/FlightsPanelTest.java) cover role-specific actions and booking-button eligibility.

---

## Related documentation

[Documentation index](../../README.md) · [Accounts and access](./accounts-and-access.md) · [Monthly promotions](./monthly-promotions.md) · [Data model](../data-model.md) · [Demo data](../../reference/demo-data.md) · [Persistence development](../../contributing/persistence.md)
