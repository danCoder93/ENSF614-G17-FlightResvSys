package business.domain.flight;

import java.time.ZoneId;
import java.util.Objects;

/** Reference summary of an airport used when creating routes. */
public record AirportOption(String airportCode, String displayName, ZoneId timeZone) {
  public AirportOption {
    airportCode = requireNonBlank(airportCode, "airportCode");
    displayName = requireNonBlank(displayName, "displayName");
    Objects.requireNonNull(timeZone, "timeZone");
  }

  private static String requireNonBlank(String value, String field) {
    Objects.requireNonNull(value, field);
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return trimmed;
  }
}
