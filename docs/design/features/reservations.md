# Booking and reservation management

This feature design explains booking creation, modification, cancellation, simulated payment, seat availability, and reservation history. See [accounts and access](./accounts-and-access.md) for authentication and shared authorization rules, and the [data model](../data-model.md#logical-model) for entity relationships.

## Start the application and sign in

See the [README](../../../README.md#quick-start) for launch instructions and database configuration, and [Demo data](../../reference/demo-data.md#demo-accounts-and-booking-scenarios) for accounts and sample bookings. The demonstration flights depart on December 15, 2026; booking and modification require an upcoming flight.

## Roles and permissions

Reservation operations follow the [roles and permissions defined in Accounts and access](./accounts-and-access.md#roles-and-permissions).

## Booking workflow

1. In **Flights**, search for an upcoming flight and select it to load its details and seat availability. **Book selected flight** becomes available after the selected flight's details show a scheduled flight with seats available and no background operation is running.
2. Choose a passenger count, review the fare per passenger and total, and select **Create booking**. The service rechecks the stored fare, itinerary, departure time, and available seats before saving.
3. The application shows a booking reference and `PENDING_PAYMENT` status. The reference stays with the booking through later changes.
4. Open **My Bookings** to view reservations. Select a pending booking and choose **Pay now** to pay (see [Payment](#payment)). Use **View history** to inspect saved revisions and payment attempts, including for cancelled bookings.

Searching or refreshing clears the flight selection and requires another detail check before booking. After creation, the flight list refreshes with the current filters and sort order.

## Modification and cancellation

In **Reservations**, a Flight Agent selects a booking and chooses **Modify booking**. The agent can select another upcoming, scheduled flight or change the passenger count, then select **Save changes**. The service checks capacity and recalculates the total using the selected flight's current fare. A change must alter the flight or passenger count.

In **My Bookings**, a customer selects a booking and chooses **Cancel booking**, then confirms the cancellation. The booking remains in the list with a `CANCELLED` status and its history is retained.

Cancelled bookings and bookings whose departure time has passed cannot be modified or cancelled. Changes also carry the displayed revision number; an outdated revision is rejected so that it cannot overwrite a newer change. Restrictions on changing paid bookings are described below.

## Seat availability and reservation history

Bookings reserve a passenger count against flight capacity. The application does not assign numbered seats or provide a seat map. Pending and confirmed bookings hold seats; cancelled bookings do not. Moving a booking releases seats on the original flight and consumes seats on the replacement. A change on the same flight includes the booking's existing seats when calculating available capacity.

The `reservation` table holds current booking state. The `reservation_revision` table stores an immutable snapshot after each creation, modification, and cancellation, including the itinerary, passenger count, total, currency, and status. The booking and its revision are saved in one transaction, so both succeed or both roll back. Historical itineraries are read from these snapshots.

JPA optimistic versions detect conflicting row updates, alongside the displayed revision check. The desktop application's shared worker serializes submitted reservation operations; database conflicts are reported through the common persistence error handling. See the [persistence development guide](../../contributing/persistence.md) for transaction and migration conventions.

## Payment

Payment is simulated: no money moves, no network is used, and no card number or security code is stored. Only the outcome is saved in `payment_record` (method `SIMULATED_CARD`).

### Paying

In **My Bookings**, a customer selects an upcoming `PENDING_PAYMENT` booking and chooses **Pay now**, then enters a cardholder name, card number, expiry (`MM/YY`) and security code. The card number must pass a Luhn check and the expiry must not be in the past. The amount is always the booking's current total and currency, never a value typed by the user.

The simulated gateway decides the outcome from the last four digits of the card:

| Card | Result |
| --- | --- |
| `4242 4242 4242 4242` (or any other valid card) | Approved |
| Ending `0002`, such as `4000 0000 0000 0002` | Declined |
| Ending `9995`, such as `4000 0000 0000 9995` | Declined, insufficient funds |

A declined card is a normal result: the attempt is kept as `FAILED`, the booking stays `PENDING_PAYMENT`, and the customer can try another card. An approved attempt is kept as `SUCCEEDED`, the booking becomes `CONFIRMED`, and a `CONFIRMED` history revision is appended.

### Rules

Only the customer who owns the booking can pay it; flight agents and administrators cannot. The service rejects a payment when the displayed revision is outdated, the booking is cancelled or already paid, the flight has departed, or the card has expired.

The service records a `PENDING` attempt priced at the booking's current revision, calls the gateway outside any database transaction, then completes the attempt in a second transaction. An approved attempt confirms the booking only if the booking is still `PENDING_PAYMENT` at the revision that was priced. If it changed in the meantime (for example, an agent modified it), the attempt is recorded as `FAILED`, nothing is confirmed, and the customer is asked to refresh. The attempt, the status change and the history revision commit together. Starting a new attempt closes any earlier `PENDING` attempt for the same booking as `FAILED`, so a crash during payment leaves a retryable booking rather than a stuck one.

Payment attempts appear under **View history** for the booking's owner and for flight agents. Cancellation does not issue a refund. Pending bookings can change to another eligible flight or passenger count, including a different fare or currency, and the next payment uses the new total. Confirmed bookings can change only when the total and currency stay the same, because payment adjustments are not supported and the schema permits only one successful payment per reservation. Monetary amounts use integer minor units with a currency code.

Coupon redemption is not implemented. See [monthly promotions](./monthly-promotions.md#promotional-content-and-future-discounts) for promotional content and the boundary with future discounts.

### Replacing the simulator

`SimulatedPaymentGateway` implements the `PaymentGateway` interface. A real processor would be another implementation passed to `PaymentService` in `FlightReservationApplication`; no other class changes.

## Implementation references

| Layer | Component | Responsibility |
| --- | --- | --- |
| Presentation | [BookingDialog](../../../src/presentation/reservation/BookingDialog.java) and [ReservationsPanel](../../../src/presentation/reservation/ReservationsPanel.java) | Collect booking choices and display reservations and history. |
| Application | [ReservationService](../../../src/business/application/reservation/ReservationService.java) | Enforce authorization, booking rules, current quotes, and capacity. |
| Domain | [Reservation](../../../src/business/domain/reservation/Reservation.java) and [ReservationRevision](../../../src/business/domain/reservation/ReservationRevision.java) | Represent current bookings and historical snapshots without persistence dependencies. |
| Business interface | [ReservationRepository](../../../src/business/interfaces/reservation/ReservationRepository.java) | Define reservation queries and writes within a transaction. |
| Data | [JpaReservationRepository](../../../src/data/jpa/reservation/JpaReservationRepository.java) | Persist bookings and revisions and map them to domain views. |
| Persistence entity | [ReservationEntity](../../../src/data/jpa/entity/ReservationEntity.java) | Update flight, passenger count, and price together in one modification revision. |
| Presentation | [PaymentDialog](../../../src/presentation/reservation/PaymentDialog.java) | Collect simulated card details and validate their format. |
| Application | [PaymentService](../../../src/business/application/payment/PaymentService.java) and [SimulatedPaymentGateway](../../../src/business/application/payment/SimulatedPaymentGateway.java) | Enforce ownership and booking state, record attempts, decide the simulated outcome, and confirm the booking. |
| Domain | [CardDetails](../../../src/business/domain/payment/CardDetails.java), [PaymentRecord](../../../src/business/domain/payment/PaymentRecord.java) and [PaymentReceipt](../../../src/business/domain/payment/PaymentReceipt.java) | Validate card input and represent attempts and results without persistence dependencies. |
| Business interface | [PaymentRepository](../../../src/business/interfaces/payment/PaymentRepository.java) and [PaymentGateway](../../../src/business/interfaces/payment/PaymentGateway.java) | Define payment storage within a transaction and the approval boundary. |
| Data | [JpaPaymentRepository](../../../src/data/jpa/payment/JpaPaymentRepository.java) | Persist attempts and apply confirmation with its history revision in one transaction. |

[AccessFrame](../../../src/presentation/access/AccessFrame.java) connects the views to the services through [AccessTasks](../../../src/presentation/access/AccessTasks.java). Database work runs in the background; Swing updates run on the event-dispatch thread. Session-generation checks suppress results from an ended session.

[ReservationFlowTest](../../../tests/data/jpa/reservation/ReservationFlowTest.java) covers booking changes, capacity, authorization, revision history, and persistence across database reopening. [PaymentServiceTest](../../../tests/business/application/payment/PaymentServiceTest.java), [CardDetailsTest](../../../tests/business/domain/payment/CardDetailsTest.java) and [PaymentFlowTest](../../../tests/data/jpa/payment/PaymentFlowTest.java) cover payment rules, outcomes, stale attempts, authorization and persistence. [ReservationsPanelTest](../../../tests/presentation/reservation/ReservationsPanelTest.java), [PaymentActionsTest](../../../tests/presentation/reservation/PaymentActionsTest.java) and [FlightsPanelTest](../../../tests/presentation/flight/FlightsPanelTest.java) cover role-specific actions and booking-button eligibility.

---

## Related documentation

[Documentation index](../../README.md) · [Accounts and access](./accounts-and-access.md) · [Monthly promotions](./monthly-promotions.md) · [Data model](../data-model.md) · [Demo data](../../reference/demo-data.md) · [Persistence development](../../contributing/persistence.md)
