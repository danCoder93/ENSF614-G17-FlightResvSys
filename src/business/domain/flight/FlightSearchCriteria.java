package business.domain.flight;

import business.domain.validation.TextPolicy;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Optional search filters for querying scheduled flights. */
public record FlightSearchCriteria(
    String origin, String destination, LocalDate departureDate, String airline) {
  private static final int MAX_TEXT_LENGTH = 120;
  private static final FlightSearchCriteria EMPTY =
      new FlightSearchCriteria(null, null, null, null);

  public FlightSearchCriteria {
    origin = normalizeOptional(origin, "Origin");
    destination = normalizeOptional(destination, "Destination");
    airline = normalizeOptional(airline, "Airline");
  }

  public static FlightSearchCriteria empty() {
    return EMPTY;
  }

  public static FlightSearchCriteria parse(
      String origin, String destination, String departureDateText, String airline) {
    LocalDate parsedDate = parseOptionalDate(departureDateText);
    return new FlightSearchCriteria(origin, destination, parsedDate, airline);
  }

  public boolean isEmpty() {
    return origin == null && destination == null && departureDate == null && airline == null;
  }

  private static String normalizeOptional(String value, String label) {
    if (value == null) {
      return null;
    }
    if (!TextPolicy.isWellFormed(value)) {
      throw new IllegalArgumentException(label + " contains unsupported characters.");
    }
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    if (trimmed.length() > MAX_TEXT_LENGTH) {
      throw new IllegalArgumentException(
          label + " must be at most " + MAX_TEXT_LENGTH + " characters.");
    }
    return trimmed;
  }

  private static LocalDate parseOptionalDate(String value) {
    if (value == null) {
      return null;
    }
    if (!TextPolicy.isWellFormed(value)) {
      throw new IllegalArgumentException(
          "Enter departure date as YYYY-MM-DD (for example, 2026-12-15).");
    }
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      return null;
    }
    try {
      return LocalDate.parse(trimmed);
    } catch (DateTimeParseException exception) {
      throw new IllegalArgumentException(
          "Enter departure date as YYYY-MM-DD (for example, 2026-12-15).");
    }
  }
}
