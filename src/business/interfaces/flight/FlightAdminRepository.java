package business.interfaces.flight;

import business.domain.flight.AircraftCreateCommand;
import business.domain.flight.AircraftOption;
import business.domain.flight.AircraftUpdateCommand;
import business.domain.flight.AirlineOption;
import business.domain.flight.AirportOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightEditData;
import business.domain.flight.FlightUpdateCommand;
import business.domain.flight.RouteCreateCommand;
import business.domain.flight.RouteOption;
import business.domain.flight.RouteUpdateCommand;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

// Adapter Pattern - Target
/** Persistence contract for administrator flight, route, and aircraft management operations. */
public interface FlightAdminRepository {
  List<AirlineOption> findActiveAirlines();

  List<AirportOption> findAllAirports();

  boolean existsAirport(String airportCode);

  List<RouteOption> findActiveRoutes();

  List<RouteOption> findAllRoutes();

  List<AircraftOption> findActiveAircraft();

  List<AircraftOption> findAllAircraft();

  Optional<AirlineOption> findAirlineById(long airlineId);

  Optional<RouteOption> findRouteById(long routeId);

  Optional<AircraftOption> findAircraftById(long aircraftId);

  Optional<FlightEditData> findFlightForEdit(long flightId);

  boolean existsFlight(long airlineId, String flightNumber, Instant departureAtUtc);

  boolean existsOtherFlight(
      long excludeFlightId, long airlineId, String flightNumber, Instant departureAtUtc);

  boolean existsRoute(String originCode, String destinationCode);

  boolean existsAircraftRegistration(String registrationCode, Long excludeAircraftId);

  int findMaxScheduledSeatCapacityForAircraft(long aircraftId);

  boolean hasReservationReferences(long flightId);

  FlightDetails createFlight(FlightCreateCommand command);

  FlightDetails updateFlight(
      FlightUpdateCommand command,
      long actorAccountId,
      boolean itineraryChanged,
      Instant changedAtUtc);

  void deleteFlight(long flightId);

  RouteOption createRoute(RouteCreateCommand command);

  RouteOption updateRoute(RouteUpdateCommand command);

  AircraftOption createAircraft(AircraftCreateCommand command);

  AircraftOption updateAircraft(AircraftUpdateCommand command);
}
