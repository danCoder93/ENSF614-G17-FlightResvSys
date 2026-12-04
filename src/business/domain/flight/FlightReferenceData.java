package business.domain.flight;

import java.util.List;
import java.util.Objects;

/** Active reference options needed to add a new flight. */
public record FlightReferenceData(
    List<AirlineOption> activeAirlines,
    List<RouteOption> activeRoutes,
    List<AircraftOption> activeAircraft) {
  public FlightReferenceData {
    activeAirlines = List.copyOf(Objects.requireNonNull(activeAirlines, "activeAirlines"));
    activeRoutes = List.copyOf(Objects.requireNonNull(activeRoutes, "activeRoutes"));
    activeAircraft = List.copyOf(Objects.requireNonNull(activeAircraft, "activeAircraft"));
  }
}
