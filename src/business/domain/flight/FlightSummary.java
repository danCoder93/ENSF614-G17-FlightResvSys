package business.domain.flight;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Objects;

/** Read-only flight summary presented during flight search and viewing. */
public record FlightSummary(
    long flightId,
    String flightNumber,
    String airlineCode,
    String airlineName,
    String originCode,
    String originName,
    ZoneId originTimeZone,
    String destinationCode,
    String destinationName,
    ZoneId destinationTimeZone,
    Instant departureAtUtc,
    Instant arrivalAtUtc,
    long fareMinor,
    String fareCurrency,
    int seatCapacity,
    int availableSeats) {
  public FlightSummary {
    if (flightId <= 0) {
      throw new IllegalArgumentException("flightId must be positive");
    }
    flightNumber = requireNonBlank(flightNumber, "flightNumber");
    airlineCode = requireNonBlank(airlineCode, "airlineCode");
    airlineName = requireNonBlank(airlineName, "airlineName");
    originCode = requireNonBlank(originCode, "originCode");
    originName = requireNonBlank(originName, "originName");
    Objects.requireNonNull(originTimeZone, "originTimeZone");
    destinationCode = requireNonBlank(destinationCode, "destinationCode");
    destinationName = requireNonBlank(destinationName, "destinationName");
    Objects.requireNonNull(destinationTimeZone, "destinationTimeZone");
    Objects.requireNonNull(departureAtUtc, "departureAtUtc");
    Objects.requireNonNull(arrivalAtUtc, "arrivalAtUtc");
    if (!arrivalAtUtc.isAfter(departureAtUtc)) {
      throw new IllegalArgumentException("arrivalAtUtc must be after departureAtUtc");
    }
    if (fareMinor < 0) {
      throw new IllegalArgumentException("fareMinor must not be negative");
    }
    fareCurrency = requireNonBlank(fareCurrency, "fareCurrency");
    if (seatCapacity <= 0) {
      throw new IllegalArgumentException("seatCapacity must be positive");
    }
    if (availableSeats < 0 || availableSeats > seatCapacity) {
      throw new IllegalArgumentException("availableSeats must be between 0 and seatCapacity");
    }
  }

  private static String requireNonBlank(String value, String name) {
    Objects.requireNonNull(value, name);
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException(name + " must not be blank");
    }
    return trimmed;
  }
}
