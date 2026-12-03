package business.domain.flight;

import business.domain.access.AccessFailure;

/** Validated command for updating an aircraft's model, registration, capacity, or status. */
public record AircraftUpdateCommand(
    long aircraftId, String model, String registrationCode, int capacity, boolean active) {
  public AircraftUpdateCommand {
    if (aircraftId <= 0) {
      throw validation("aircraft", "Select a valid aircraft.");
    }
    model = AircraftCreateCommand.normalizeModel(model);
    registrationCode = AircraftCreateCommand.normalizeRegistration(registrationCode);
    if (capacity <= 0) {
      throw validation("capacity", "Aircraft capacity must be a positive whole number.");
    }
  }

  private static AccessFailure validation(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }
}
