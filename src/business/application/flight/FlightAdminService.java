package business.application.flight;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.access.Permission;
import business.domain.flight.AircraftCreateCommand;
import business.domain.flight.AircraftOption;
import business.domain.flight.AircraftUpdateCommand;
import business.domain.flight.AirlineOption;
import business.domain.flight.AirportOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightEditData;
import business.domain.flight.FlightReferenceData;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import business.domain.flight.FlightUpdateCommand;
import business.domain.flight.RouteCreateCommand;
import business.domain.flight.RouteOption;
import business.domain.flight.RouteUpdateCommand;
import business.interfaces.access.CurrentSession;
import business.interfaces.flight.FlightAdminRepository;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Coordinates administrator-only flight management operations. */
public final class FlightAdminService {
  private final TransactionBoundary<FlightRepositoryScope> transactions;
  private final CurrentSession session;
  private final AuthorizationPolicy authorization;
  private final Clock clock;

  public FlightAdminService(
      TransactionBoundary<FlightRepositoryScope> transactions,
      CurrentSession session,
      AuthorizationPolicy authorization) {
    this(transactions, session, authorization, Clock.systemUTC());
  }

  public FlightAdminService(
      TransactionBoundary<FlightRepositoryScope> transactions,
      CurrentSession session,
      AuthorizationPolicy authorization,
      Clock clock) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.session = Objects.requireNonNull(session, "session");
    this.authorization = Objects.requireNonNull(authorization, "authorization");
    this.clock = Objects.requireNonNull(clock, "clock");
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

  public Optional<FlightEditData> loadFlightForEdit(long flightId) {
    requireAdminPermission();
    if (flightId <= 0) {
      return Optional.empty();
    }
    return transactions.execute(scope -> scope.admin().findFlightForEdit(flightId));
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

  public FlightDetails updateFlight(FlightUpdateCommand command) {
    AuthenticatedPrincipal principal = requireAdminPermission();
    Objects.requireNonNull(command, "command");
    return transactions.execute(
        scope -> {
          FlightAdminRepository admin = scope.admin();
          FlightEditData current =
              admin
                  .findFlightForEdit(command.flightId())
                  .orElseThrow(
                      () ->
                          validation(
                              "flight",
                              "Selected flight is no longer available. Refresh the list."));
          if (current.version() != command.expectedVersion()) {
            throw new AccessFailure(
                AccessFailure.Code.STALE_EDIT,
                null,
                "The flight changed. Refresh and review it before saving again.");
          }

          FlightSummary existing = current.details().summary();
          boolean itineraryChanged =
              !command.departureAtUtc().equals(existing.departureAtUtc())
                  || !command.arrivalAtUtc().equals(existing.arrivalAtUtc());
          boolean unchanged =
              !itineraryChanged
                  && command.aircraftId() == current.aircraftId()
                  && command.seatCapacity() == existing.seatCapacity()
                  && command.fareMinor() == existing.fareMinor()
                  && command.fareCurrency().equals(existing.fareCurrency())
                  && command.status() == current.details().status();
          if (unchanged) {
            throw validation(null, "Change at least one flight detail before saving.");
          }
          if (itineraryChanged) {
            authorization.require(principal, Permission.MANAGE_SCHEDULES);
          }

          AircraftOption aircraft = resolveAircraft(admin, current, command.aircraftId());
          if (command.seatCapacity() < current.bookedSeats()) {
            throw validation(
                "seatCapacity",
                "Seat capacity cannot be less than currently booked seats ("
                    + current.bookedSeats()
                    + ").");
          }
          if (command.seatCapacity() > aircraft.capacity()) {
            throw validation(
                "seatCapacity",
                "Seat capacity cannot exceed the selected aircraft capacity ("
                    + aircraft.capacity()
                    + ").");
          }
          if (!command.departureAtUtc().equals(existing.departureAtUtc())
              && admin.existsOtherFlight(
                  command.flightId(),
                  current.airlineId(),
                  existing.flightNumber(),
                  command.departureAtUtc())) {
            throw validation(
                "departure",
                "Another flight with this airline, flight number, and departure time already exists.");
          }
          return admin.updateFlight(
              command, principal.accountId(), itineraryChanged, clock.instant());
        });
  }

  public FlightDetails removeOutdatedFlight(long flightId) {
    requireAdminPermission();
    if (flightId <= 0) {
      throw validation("flight", "Select a valid flight to remove.");
    }
    return transactions.execute(
        scope -> {
          FlightAdminRepository admin = scope.admin();
          FlightEditData current =
              admin
                  .findFlightForEdit(flightId)
                  .orElseThrow(
                      () ->
                          validation(
                              "flight",
                              "Selected flight is no longer available. Refresh the list."));
          FlightDetails details = current.details();
          boolean pastDeparture = !details.summary().departureAtUtc().isAfter(clock.instant());
          boolean nonScheduled = details.status() != FlightScheduleStatus.SCHEDULED;
          if (!pastDeparture && !nonScheduled) {
            throw validation(
                "flight",
                "Only outdated flights (past departure or cancelled/departed/completed) can be removed. Cancel the flight first if you want to remove it.");
          }
          if (admin.hasReservationReferences(flightId)) {
            throw validation(
                "flight",
                "This flight has reservation records and cannot be deleted. Keep it cancelled or completed to preserve booking history.");
          }
          admin.deleteFlight(flightId);
          return details;
        });
  }

  public List<AirportOption> listAirports() {
    requirePermission(Permission.MANAGE_ROUTES);
    return List.copyOf(transactions.execute(scope -> scope.admin().findAllAirports()));
  }

  public List<RouteOption> listAllRoutes() {
    requirePermission(Permission.MANAGE_ROUTES);
    return List.copyOf(transactions.execute(scope -> scope.admin().findAllRoutes()));
  }

  public RouteOption createRoute(RouteCreateCommand command) {
    requirePermission(Permission.MANAGE_ROUTES);
    Objects.requireNonNull(command, "command");
    return transactions.execute(
        scope -> {
          FlightAdminRepository admin = scope.admin();
          if (!admin.existsAirport(command.originCode())) {
            throw validation("origin", "Selected origin airport does not exist.");
          }
          if (!admin.existsAirport(command.destinationCode())) {
            throw validation("destination", "Selected destination airport does not exist.");
          }
          if (admin.existsRoute(command.originCode(), command.destinationCode())) {
            throw validation(
                "route",
                "A route from "
                    + command.originCode()
                    + " to "
                    + command.destinationCode()
                    + " already exists.");
          }
          return admin.createRoute(command);
        });
  }

  public RouteOption updateRoute(RouteUpdateCommand command) {
    requirePermission(Permission.MANAGE_ROUTES);
    Objects.requireNonNull(command, "command");
    return transactions.execute(
        scope -> {
          FlightAdminRepository admin = scope.admin();
          admin
              .findRouteById(command.routeId())
              .orElseThrow(
                  () -> validation("route", "Selected route no longer exists. Refresh the list."));
          return admin.updateRoute(command);
        });
  }

  public List<AircraftOption> listAllAircraft() {
    requirePermission(Permission.MANAGE_AIRCRAFT);
    return List.copyOf(transactions.execute(scope -> scope.admin().findAllAircraft()));
  }

  public AircraftOption createAircraft(AircraftCreateCommand command) {
    requirePermission(Permission.MANAGE_AIRCRAFT);
    Objects.requireNonNull(command, "command");
    return transactions.execute(
        scope -> {
          FlightAdminRepository admin = scope.admin();
          if (command.registrationCode() != null
              && admin.existsAircraftRegistration(command.registrationCode(), null)) {
            throw validation(
                "registrationCode", "An aircraft with this registration code already exists.");
          }
          return admin.createAircraft(command);
        });
  }

  public AircraftOption updateAircraft(AircraftUpdateCommand command) {
    requirePermission(Permission.MANAGE_AIRCRAFT);
    Objects.requireNonNull(command, "command");
    return transactions.execute(
        scope -> {
          FlightAdminRepository admin = scope.admin();
          admin
              .findAircraftById(command.aircraftId())
              .orElseThrow(
                  () ->
                      validation(
                          "aircraft", "Selected aircraft no longer exists. Refresh the list."));
          if (command.registrationCode() != null
              && admin.existsAircraftRegistration(
                  command.registrationCode(), command.aircraftId())) {
            throw validation(
                "registrationCode", "An aircraft with this registration code already exists.");
          }
          int maxScheduledCapacity =
              admin.findMaxScheduledSeatCapacityForAircraft(command.aircraftId());
          if (command.capacity() < maxScheduledCapacity) {
            throw validation(
                "capacity",
                "Aircraft capacity cannot be lower than an existing scheduled flight's seat capacity ("
                    + maxScheduledCapacity
                    + ").");
          }
          return admin.updateAircraft(command);
        });
  }

  private AuthenticatedPrincipal requirePermission(Permission permission) {
    AuthenticatedPrincipal principal = session.requirePrincipal();
    authorization.require(principal, permission);
    return principal;
  }

  private static AircraftOption resolveAircraft(
      FlightAdminRepository admin, FlightEditData current, long requestedAircraftId) {
    AircraftOption aircraft =
        admin
            .findAircraftById(requestedAircraftId)
            .orElseThrow(
                () -> validation("aircraft", "Selected aircraft is not active or missing."));
    if (requestedAircraftId != current.aircraftId() && !aircraft.active()) {
      throw validation("aircraft", "Selected aircraft is not active or missing.");
    }
    return aircraft;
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
