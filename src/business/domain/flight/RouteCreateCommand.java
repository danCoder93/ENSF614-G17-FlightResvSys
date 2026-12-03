package business.domain.flight;

import business.domain.access.AccessFailure;
import business.domain.validation.TextPolicy;
import java.util.Locale;

/** Validated command for creating a directional route between two distinct airports. */
public record RouteCreateCommand(String originCode, String destinationCode, Long distanceMeters) {
  public RouteCreateCommand {
    originCode = normalizeAirportCode(originCode, "origin", "Origin");
    destinationCode = normalizeAirportCode(destinationCode, "destination", "Destination");
    if (originCode.equals(destinationCode)) {
      throw validation("destination", "Origin and destination airports must be different.");
    }
    if (distanceMeters != null && distanceMeters <= 0) {
      throw validation("distance", "Route distance must be a positive number.");
    }
  }

  private static String normalizeAirportCode(String value, String field, String label) {
    if (value == null || !TextPolicy.isWellFormed(value)) {
      throw validation(field, label + " airport is required.");
    }
    String normalized = value.trim().toUpperCase(Locale.ROOT);
    if (normalized.length() != 3 || !normalized.chars().allMatch(c -> c >= 'A' && c <= 'Z')) {
      throw validation(field, label + " airport must be a 3-letter IATA code.");
    }
    return normalized;
  }

  private static AccessFailure validation(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }
}
