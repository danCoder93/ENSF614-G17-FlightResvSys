package business.domain.reservation;

import java.time.Instant;
import java.time.ZoneId;

/** Materialized booking read model; contains no persistence objects or Swing components. */
public record Reservation(
    long id,
    long ownerAccountId,
    String customerName,
    long flightId,
    String confirmationCode,
    Status status,
    int passengers,
    long totalMinor,
    String currency,
    int revision,
    String flightNumber,
    String origin,
    String destination,
    Instant departure,
    ZoneId departureZone,
    Instant bookedAt) {
  public enum Status {
    PENDING_PAYMENT,
    CONFIRMED,
    CANCELLED
  }

  public boolean active() {
    return status != Status.CANCELLED;
  }
}
