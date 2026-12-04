package business.domain.flight;

import java.util.Objects;

/** Reference summary of an aircraft used during flight administration. */
public record AircraftOption(
    long aircraftId, String model, String registrationCode, int capacity, boolean active) {
  public AircraftOption {
    if (aircraftId <= 0) {
      throw new IllegalArgumentException("aircraftId must be positive");
    }
    model = requireNonBlank(model, "model");
    registrationCode = normalizeOptional(registrationCode);
    if (capacity <= 0) {
      throw new IllegalArgumentException("capacity must be positive");
    }
  }

  private static String requireNonBlank(String value, String field) {
    Objects.requireNonNull(value, field);
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return trimmed;
  }

  private static String normalizeOptional(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }
}
