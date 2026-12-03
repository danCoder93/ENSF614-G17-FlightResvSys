package business.application.flight;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.access.Permission;
import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightReferenceData;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.RouteOption;
import business.interfaces.access.CurrentSession;
import business.interfaces.flight.FlightAdminRepository;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import java.util.List;
import java.util.Objects;

/** Coordinates administrator-only flight management operations. */
public final class FlightAdminService {
  private final TransactionBoundary<FlightRepositoryScope> transactions;
  private final CurrentSession session;
  private final AuthorizationPolicy authorization;

  public FlightAdminService(
      TransactionBoundary<FlightRepositoryScope> transactions,
      CurrentSession session,
      AuthorizationPolicy authorization) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.session = Objects.requireNonNull(session, "session");
    this.authorization = Objects.requireNonNull(authorization, "authorization");
  }

  public List<FlightDetails> listAllFlights() {
    requireAdminPermission();
    return List.copyOf(
        transactions.execute(
            scope -> scope.flights().searchFlightSchedules(FlightSearchCriteria.empty(), null)));
  }

  public FlightReferenceData loadCreateOptions() {
    requireAdminPermission();
    return transactions.execute(
        scope -> {
          FlightAdminRepository admin = scope.admin();
          return new FlightReferenceData(
              admin.findActiveAirlines(), admin.findActiveRoutes(), admin.findActiveAircraft());
        });
  }

  public FlightDetails createFlight(FlightCreateCommand command) {
    requireAdminPermission();
    Objects.requireNonNull(command, "command");
    return transactions.execute(
        scope -> {
          FlightAdminRepository admin = scope.admin();
          AirlineOption airline =
              admin
                  .findAirlineById(command.airlineId())
                  .filter(AirlineOption::active)
                  .orElseThrow(
                      () -> validation("airline", "Selected airline is not active or missing."));
          RouteOption route =
              admin
                  .findRouteById(command.routeId())
                  .filter(RouteOption::active)
                  .orElseThrow(
                      () -> validation("route", "Selected route is not active or missing."));
          AircraftOption aircraft =
              admin
                  .findAircraftById(command.aircraftId())
                  .filter(AircraftOption::active)
                  .orElseThrow(
                      () -> validation("aircraft", "Selected aircraft is not active or missing."));
          if (command.seatCapacity() > aircraft.capacity()) {
            throw validation(
                "seatCapacity",
                "Seat capacity cannot exceed the selected aircraft capacity ("
                    + aircraft.capacity()
                    + ").");
          }
          if (admin.existsFlight(
              airline.airlineId(), command.flightNumber(), command.departureAtUtc())) {
            throw validation(
                "flightNumber",
                "A flight with this airline, flight number, and departure time already exists.");
          }
          return admin.createFlight(
              new FlightCreateCommand(
                  command.flightNumber(),
                  airline.airlineId(),
                  route.routeId(),
                  aircraft.aircraftId(),
                  command.seatCapacity(),
                  command.departureAtUtc(),
                  command.arrivalAtUtc(),
                  command.fareMinor(),
                  command.fareCurrency()));
        });
  }

  private AuthenticatedPrincipal requireAdminPermission() {
    AuthenticatedPrincipal principal = session.requirePrincipal();
    authorization.require(principal, Permission.MANAGE_FLIGHTS);
    return principal;
  }

  private static AccessFailure validation(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }
}
