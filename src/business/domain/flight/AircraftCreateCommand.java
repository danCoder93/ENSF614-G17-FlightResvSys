package business.domain.flight;

import business.domain.access.AccessFailure;
import business.domain.validation.TextPolicy;
import java.util.Locale;

/** Validated command for adding a new aircraft to the fleet. */
public record AircraftCreateCommand(String model, String registrationCode, int capacity) {
  public AircraftCreateCommand {
    model = normalizeModel(model);
    registrationCode = normalizeRegistration(registrationCode);
    if (capacity <= 0) {
      throw validation("capacity", "Aircraft capacity must be a positive whole number.");
    }
  }

  static String normalizeModel(String value) {
    if (value == null || !TextPolicy.isWellFormed(value)) {
      throw validation("model", "Aircraft model is required.");
    }
    String trimmed = value.trim();
    if (trimmed.isEmpty() || trimmed.length() > 120) {
      throw validation("model", "Aircraft model must be between 1 and 120 characters.");
    }
    return trimmed;
  }

  static String normalizeRegistration(String value) {
    if (value == null) {
      return null;
    }
    if (!TextPolicy.isWellFormed(value)) {
      throw validation("registrationCode", "Registration code contains unsupported characters.");
    }
    String trimmed = value.trim().toUpperCase(Locale.ROOT);
    if (trimmed.isEmpty()) {
      return null;
    }
    if (trimmed.length() > 32) {
      throw validation("registrationCode", "Registration code must be at most 32 characters.");
    }
    return trimmed;
  }

  private static AccessFailure validation(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }
}
