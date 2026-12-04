package business.domain.flight;

import java.util.List;
import java.util.Objects;

/** Snapshot of an existing flight and selectable aircraft used to edit or reschedule it. */
public record FlightEditData(
    FlightDetails details,
    long airlineId,
    long aircraftId,
    long version,
    int bookedSeats,
    List<AircraftOption> availableAircraft) {
  public FlightEditData {
    Objects.requireNonNull(details, "details");
    if (airlineId <= 0) {
      throw new IllegalArgumentException("airlineId must be positive");
    }
    if (aircraftId <= 0) {
      throw new IllegalArgumentException("aircraftId must be positive");
    }
    if (version < 0) {
      throw new IllegalArgumentException("version must not be negative");
    }
    if (bookedSeats < 0) {
      throw new IllegalArgumentException("bookedSeats must not be negative");
    }
    availableAircraft = List.copyOf(Objects.requireNonNull(availableAircraft, "availableAircraft"));
  }
}
