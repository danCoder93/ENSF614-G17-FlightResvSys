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

The `reservation` table holds current booking state. The `reservation_revision` table stores an immutable snapshot when a booking is created, modified, confirmed, or cancelled, including the itinerary, passenger count, total, currency, and status. The booking and its revision are saved in one transaction. Historical itineraries are read from these snapshots.

JPA optimistic versions detect conflicting row updates, alongside the displayed revision check. The desktop application's shared worker serializes submitted reservation operations; database conflicts are reported through the common persistence error handling. See the [persistence development guide](../../contributing/persistence.md) for transaction and migration conventions.

## Payment

Only the customer who owns an upcoming, pending booking can pay it. In **My Bookings**, select the booking, choose **Pay now**, and enter the [demo card details](../../reference/demo-data.md#simulated-payment-test-cards). The application uses the booking's current total and currency. Payment is simulated: no money moves, no network is used, and card details are not stored.

An approval confirms the booking and adds a confirmation revision. A decline is recorded as a failed attempt; the booking stays pending and the customer can retry. Customers and flight agents can see payment attempts for bookings they can access under **View history**.

The application records a pending attempt against the current booking revision. The flight must still be scheduled both when the attempt starts and when the application confirms it. If the booking changes or the flight is no longer scheduled during payment, an approval is recorded as a failed attempt instead of confirming the booking. A successful payment, booking confirmation, and history revision commit together. Retrying closes any earlier pending attempt.

Pending bookings can change fare or currency before payment. Confirmed bookings can change only if the total and currency stay the same. Payment adjustments and refunds are not supported. See [monthly promotions](./monthly-promotions.md#promotional-content-and-future-discounts) for the limits on coupon redemption.

## Implementation references

[ReservationService](../../../src/business/application/reservation/ReservationService.java) coordinates booking changes and capacity checks. [JpaReservationRepository](../../../src/data/jpa/reservation/JpaReservationRepository.java) persists bookings and revisions.

[PaymentService](../../../src/business/application/payment/PaymentService.java) checks eligibility and calls the simulated gateway outside the database transaction. [JpaPaymentRepository](../../../src/data/jpa/payment/JpaPaymentRepository.java) records attempts and saves confirmation and history together.

See [ReservationFlowTest](../../../tests/data/jpa/reservation/ReservationFlowTest.java) and [PaymentFlowTest](../../../tests/data/jpa/payment/PaymentFlowTest.java) for representative end-to-end coverage.

---

## Related documentation

[Documentation index](../../README.md) · [Accounts and access](./accounts-and-access.md) · [Monthly promotions](./monthly-promotions.md) · [Data model](../data-model.md) · [Demo data](../../reference/demo-data.md) · [Persistence development](../../contributing/persistence.md)
