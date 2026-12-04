package business.domain.flight;

import business.domain.access.AccessFailure;
import business.domain.validation.TextPolicy;
import java.time.Instant;
import java.util.Locale;

/** Validated input command for updating or rescheduling an existing flight. */
public record FlightUpdateCommand(
    long flightId,
    long expectedVersion,
    long aircraftId,
    int seatCapacity,
    Instant departureAtUtc,
    Instant arrivalAtUtc,
    long fareMinor,
    String fareCurrency,
    FlightScheduleStatus status) {
  public FlightUpdateCommand {
    if (flightId <= 0) {
      throw validation("flight", "Select a valid flight to update.");
    }
    if (expectedVersion < 0) {
      throw validation("version", "Invalid flight version.");
    }
    if (aircraftId <= 0) {
      throw validation("aircraft", "Select an aircraft.");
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
    if (status == null) {
      throw validation("status", "Select a flight status.");
    }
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
