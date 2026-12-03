package business.domain.reservation;

import java.time.Instant;
import java.time.ZoneId;

/** An immutable history entry, including the itinerary and fare at the time of the change. */
public record ReservationRevision(
    int number,
    String action,
    Reservation.Status status,
    String flightNumber,
    String origin,
    String destination,
    Instant departure,
    ZoneId departureZone,
    int passengers,
    long totalMinor,
    String currency,
    Instant changedAt) {}
