package business.interfaces.flight;

import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.RouteOption;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

// Adapter Pattern - Target
/** Persistence contract for administrator flight management operations. */
public interface FlightAdminRepository {
  List<AirlineOption> findActiveAirlines();

  List<RouteOption> findActiveRoutes();

  List<AircraftOption> findActiveAircraft();

  Optional<AirlineOption> findAirlineById(long airlineId);

  Optional<RouteOption> findRouteById(long routeId);

  Optional<AircraftOption> findAircraftById(long aircraftId);

  boolean existsFlight(long airlineId, String flightNumber, Instant departureAtUtc);

  FlightDetails createFlight(FlightCreateCommand command);
}
