package business.interfaces.flight;

import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightEditData;
import business.domain.flight.FlightUpdateCommand;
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

  Optional<FlightEditData> findFlightForEdit(long flightId);

  boolean existsFlight(long airlineId, String flightNumber, Instant departureAtUtc);

  boolean existsOtherFlight(
      long excludeFlightId, long airlineId, String flightNumber, Instant departureAtUtc);

  boolean hasReservationReferences(long flightId);

  FlightDetails createFlight(FlightCreateCommand command);

  FlightDetails updateFlight(
      FlightUpdateCommand command,
      long actorAccountId,
      boolean itineraryChanged,
      Instant changedAtUtc);

  void deleteFlight(long flightId);
}
