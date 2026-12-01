package business.domain.flight;

import java.time.Duration;
import java.util.Objects;

/** Detailed flight view shown when a user selects a flight and checks seat availability. */
public record FlightDetails(
    FlightSummary summary,
    String aircraftModel,
    String aircraftRegistration,
    Long routeDistanceMeters,
    FlightScheduleStatus status) {
  public FlightDetails {
    Objects.requireNonNull(summary, "summary");
    aircraftModel = requireNonBlank(aircraftModel, "aircraftModel");
    aircraftRegistration = normalizeOptional(aircraftRegistration);
    if (routeDistanceMeters != null && routeDistanceMeters <= 0) {
      throw new IllegalArgumentException("routeDistanceMeters must be positive when supplied");
    }
    Objects.requireNonNull(status, "status");
  }

  public boolean hasAvailableSeats() {
    return summary.availableSeats() > 0;
  }

  public boolean isBookable() {
    return status == FlightScheduleStatus.SCHEDULED && hasAvailableSeats();
  }

  public Duration duration() {
    return Duration.between(summary.departureAtUtc(), summary.arrivalAtUtc());
  }

  private static String requireNonBlank(String value, String name) {
    Objects.requireNonNull(value, name);
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException(name + " must not be blank");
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
