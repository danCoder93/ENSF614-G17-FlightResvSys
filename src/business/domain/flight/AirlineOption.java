package business.domain.flight;

import java.util.Objects;

/** Reference summary of an airline used during flight administration. */
public record AirlineOption(long airlineId, String airlineCode, String name, boolean active) {
  public AirlineOption {
    if (airlineId <= 0) {
      throw new IllegalArgumentException("airlineId must be positive");
    }
    airlineCode = requireNonBlank(airlineCode, "airlineCode");
    name = requireNonBlank(name, "name");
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
