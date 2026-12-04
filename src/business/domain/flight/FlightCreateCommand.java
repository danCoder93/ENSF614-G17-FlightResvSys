package business.domain.flight;

import business.domain.access.AccessFailure;
import business.domain.validation.TextPolicy;
import java.time.Instant;
import java.util.Locale;

/** Validated input command for creating a new scheduled flight. */
public record FlightCreateCommand(
    String flightNumber,
    long airlineId,
    long routeId,
    long aircraftId,
    int seatCapacity,
    Instant departureAtUtc,
    Instant arrivalAtUtc,
    long fareMinor,
    String fareCurrency) {
  public FlightCreateCommand {
    flightNumber = normalizeFlightNumber(flightNumber);
    if (airlineId <= 0) {
      throw validation("airline", "Select an active airline.");
    }
    if (routeId <= 0) {
      throw validation("route", "Select an active route.");
    }
    if (aircraftId <= 0) {
      throw validation("aircraft", "Select an active aircraft.");
    }
    if (seatCapacity <= 0) {
      throw validation("seatCapacity", "Seat capacity must be a positive whole number.");
    }
    if (departureAtUtc == null) {
      throw validation("departure", "Departure date and time are required.");
    }
    if (arrivalAtUtc == null) {
      throw validation("arrival", "Arrival date and time are required.");
    }
    if (!arrivalAtUtc.isAfter(departureAtUtc)) {
      throw validation("arrival", "Arrival time must be after departure time.");
    }
    if (fareMinor < 0) {
      throw validation("fare", "Fare must be zero or greater.");
    }
    fareCurrency = normalizeCurrency(fareCurrency);
  }

  private static String normalizeFlightNumber(String value) {
    if (value == null || !TextPolicy.isWellFormed(value)) {
      throw validation("flightNumber", "Flight number must contain 1 to 16 letters or digits.");
    }
    String normalized = value.trim().toUpperCase(Locale.ROOT);
    if (normalized.isEmpty() || normalized.length() > 16) {
      throw validation("flightNumber", "Flight number must contain 1 to 16 letters or digits.");
    }
    for (int index = 0; index < normalized.length(); index++) {
      char character = normalized.charAt(index);
      if (!((character >= 'A' && character <= 'Z') || (character >= '0' && character <= '9'))) {
        throw validation("flightNumber", "Flight number may contain only letters and digits.");
      }
    }
    return normalized;
  }

  private static String normalizeCurrency(String value) {
    if (value == null || !TextPolicy.isWellFormed(value)) {
      throw validation("fareCurrency", "Currency must be a 3-letter ISO code (for example, CAD).");
    }
    String normalized = value.trim().toUpperCase(Locale.ROOT);
    if (normalized.length() != 3) {
      throw validation("fareCurrency", "Currency must be a 3-letter ISO code (for example, CAD).");
    }
    for (int index = 0; index < 3; index++) {
      char character = normalized.charAt(index);
      if (character < 'A' || character > 'Z') {
        throw validation(
            "fareCurrency", "Currency must be a 3-letter ISO code (for example, CAD).");
      }
    }
    return normalized;
  }

  private static AccessFailure validation(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }
}
