package business.application.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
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
import business.interfaces.flight.FlightAdminRepository;
import business.interfaces.flight.FlightQueryRepository;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FlightAdminServiceTest {
  @Test
  void rejectsUnauthenticatedCustomerAndAgentAccess() {
    FlightCreateCommand create = validCommand(180);
    FlightUpdateCommand update =
        new FlightUpdateCommand(
            1,
            0,
            3,
            190,
            Instant.parse("2026-12-20T17:00:00Z"),
            Instant.parse("2026-12-20T22:00:00Z"),
            51000,
            "CAD",
            FlightScheduleStatus.SCHEDULED);

    Fixture loggedOut = new Fixture();
    assertForbidden(loggedOut.service::listAllFlights);
    assertForbidden(loggedOut.service::loadCreateOptions);
    assertForbidden(() -> loggedOut.service.loadFlightForEdit(1));
    assertForbidden(() -> loggedOut.service.createFlight(create));
    assertForbidden(() -> loggedOut.service.updateFlight(update));
    assertForbidden(() -> loggedOut.service.removeOutdatedFlight(1));
    assertForbidden(loggedOut.service::listAllRoutes);
    assertForbidden(loggedOut.service::listAllAircraft);

    for (UserRole role : List.of(UserRole.CUSTOMER, UserRole.FLIGHT_AGENT)) {
      Fixture fixture = new Fixture();
      fixture.login(role);
      assertForbidden(fixture.service::listAllFlights);
      assertForbidden(fixture.service::loadCreateOptions);
      assertForbidden(() -> fixture.service.loadFlightForEdit(1));
      assertForbidden(() -> fixture.service.createFlight(create));
      assertForbidden(() -> fixture.service.updateFlight(update));
      assertForbidden(() -> fixture.service.removeOutdatedFlight(1));
      assertForbidden(fixture.service::listAllRoutes);
      assertForbidden(fixture.service::listAllAircraft);
    }
  }

  @Test
  void allowsAdminToLoadOptionsCreateFlightAndEnforcesCapacityAndUniqueness() {
    Fixture fixture = new Fixture();
    fixture.login(UserRole.SYSTEM_ADMINISTRATOR);

    FlightReferenceData options = fixture.service.loadCreateOptions();
    assertEquals(1, options.activeAirlines().size());
    assertEquals(1, options.activeRoutes().size());
    assertEquals(1, options.activeAircraft().size());

    AccessFailure overCapacity =
        assertThrows(AccessFailure.class, () -> fixture.service.createFlight(validCommand(201)));
    assertEquals(AccessFailure.Code.VALIDATION, overCapacity.code());

    FlightDetails created = fixture.service.createFlight(validCommand(180));
    assertEquals("AC205", created.summary().flightNumber());
    assertEquals(180, created.summary().availableSeats());
    assertEquals(1, fixture.service.listAllFlights().size());

    AccessFailure duplicate =
        assertThrows(AccessFailure.class, () -> fixture.service.createFlight(validCommand(180)));
    assertEquals(AccessFailure.Code.VALIDATION, duplicate.code());
  }

  @Test
  void rejectsRetiredOrInactiveReferenceEntities() {
    Fixture fixture = new Fixture();
    fixture.login(UserRole.SYSTEM_ADMINISTRATOR);
    fixture.airlineActive = false;

    AccessFailure inactiveAirline =
        assertThrows(AccessFailure.class, () -> fixture.service.createFlight(validCommand(180)));
    assertEquals(AccessFailure.Code.VALIDATION, inactiveAirline.code());

    fixture.airlineActive = true;
    fixture.routeActive = false;
    AccessFailure retiredRoute =
        assertThrows(AccessFailure.class, () -> fixture.service.createFlight(validCommand(180)));
    assertEquals(AccessFailure.Code.VALIDATION, retiredRoute.code());

    fixture.routeActive = true;
    fixture.aircraftActive = false;
    AccessFailure retiredAircraft =
        assertThrows(AccessFailure.class, () -> fixture.service.createFlight(validCommand(180)));
    assertEquals(AccessFailure.Code.VALIDATION, retiredAircraft.code());
  }

  @Test
  void validatesUpdateConstraintsStaleVersionAndTracksItineraryChange() {
    Fixture fixture = new Fixture();
    fixture.login(UserRole.SYSTEM_ADMINISTRATOR);
    FlightDetails created = fixture.service.createFlight(validCommand(180));
    long flightId = created.summary().flightId();
    fixture.bookedSeats = 12;

    // Stale version fails with STALE_EDIT.
    AccessFailure stale =
        assertThrows(
            AccessFailure.class,
            () ->
                fixture.service.updateFlight(
                    new FlightUpdateCommand(
                        flightId,
                        99,
                        3,
                        180,
                        created.summary().departureAtUtc(),
                        created.summary().arrivalAtUtc(),
                        52000,
                        "CAD",
                        FlightScheduleStatus.SCHEDULED)));
    assertEquals(AccessFailure.Code.STALE_EDIT, stale.code());

    // No-op update fails validation.
    AccessFailure unchanged =
        assertThrows(
            AccessFailure.class,
            () ->
                fixture.service.updateFlight(
                    new FlightUpdateCommand(
                        flightId,
                        0,
                        3,
                        180,
                        created.summary().departureAtUtc(),
                        created.summary().arrivalAtUtc(),
                        49800,
                        "CAD",
                        FlightScheduleStatus.SCHEDULED)));
    assertEquals(AccessFailure.Code.VALIDATION, unchanged.code());

    // Capacity below booked seats fails validation.
    AccessFailure belowBooked =
        assertThrows(
            AccessFailure.class,
            () ->
                fixture.service.updateFlight(
                    new FlightUpdateCommand(
                        flightId,
                        0,
                        3,
                        11,
                        created.summary().departureAtUtc(),
                        created.summary().arrivalAtUtc(),
                        49800,
                        "CAD",
                        FlightScheduleStatus.SCHEDULED)));
    assertEquals(AccessFailure.Code.VALIDATION, belowBooked.code());

    // Fare-only update does NOT mark itineraryChanged.
    FlightDetails fareUpdated =
        fixture.service.updateFlight(
            new FlightUpdateCommand(
                flightId,
                0,
                3,
                190,
                created.summary().departureAtUtc(),
                created.summary().arrivalAtUtc(),
                52500,
                "CAD",
                FlightScheduleStatus.SCHEDULED));
    assertFalse(fixture.lastItineraryChanged);
    assertEquals(52500, fareUpdated.summary().fareMinor());
    assertEquals(190, fareUpdated.summary().seatCapacity());

    // Reschedule marks itineraryChanged = true and passes actor & clock instant.
    Instant nextDeparture = Instant.parse("2026-12-21T17:00:00Z");
    Instant nextArrival = Instant.parse("2026-12-21T22:00:00Z");
    FlightDetails rescheduled =
        fixture.service.updateFlight(
            new FlightUpdateCommand(
                flightId,
                1,
                3,
                190,
                nextDeparture,
                nextArrival,
                52500,
                "CAD",
                FlightScheduleStatus.SCHEDULED));
    assertTrue(fixture.lastItineraryChanged);
    assertEquals(nextDeparture, rescheduled.summary().departureAtUtc());
    assertEquals(10L, fixture.lastActorId);
    assertEquals(Fixture.FIXED_NOW, fixture.lastChangedAt);
  }

  @Test
  void removesOnlyOutdatedUnreferencedFlights() {
    Fixture fixture = new Fixture();
    fixture.login(UserRole.SYSTEM_ADMINISTRATOR);

    // Upcoming scheduled flight cannot be removed.
    FlightDetails upcoming = fixture.service.createFlight(validCommand(180));
    AccessFailure notOutdated =
        assertThrows(
            AccessFailure.class,
            () -> fixture.service.removeOutdatedFlight(upcoming.summary().flightId()));
    assertEquals(AccessFailure.Code.VALIDATION, notOutdated.code());

    // Cancelled flight WITH reservation history cannot be deleted.
    fixture.service.updateFlight(
        new FlightUpdateCommand(
            upcoming.summary().flightId(),
            0,
            3,
            180,
            upcoming.summary().departureAtUtc(),
            upcoming.summary().arrivalAtUtc(),
            49800,
            "CAD",
            FlightScheduleStatus.CANCELLED));
    fixture.hasReservationReferences = true;
    AccessFailure referenced =
        assertThrows(
            AccessFailure.class,
            () -> fixture.service.removeOutdatedFlight(upcoming.summary().flightId()));
    assertEquals(AccessFailure.Code.VALIDATION, referenced.code());
    assertTrue(referenced.getMessage().contains("reservation records"));

    // Cancelled flight WITHOUT reservation history is removed cleanly.
    fixture.hasReservationReferences = false;
    FlightDetails removed = fixture.service.removeOutdatedFlight(upcoming.summary().flightId());
    assertEquals("AC205", removed.summary().flightNumber());
    assertTrue(fixture.service.listAllFlights().isEmpty());

    // Past-departure scheduled flight without reservations is also removable.
    FlightDetails pastFlight =
        fixture.service.createFlight(
            new FlightCreateCommand(
                "AC101",
                1,
                2,
                3,
                180,
                Instant.parse("2026-12-01T10:00:00Z"),
                Instant.parse("2026-12-01T15:00:00Z"),
                49800,
                "CAD"));
    FlightDetails removedPast =
        fixture.service.removeOutdatedFlight(pastFlight.summary().flightId());
    assertEquals("AC101", removedPast.summary().flightNumber());
    assertTrue(fixture.service.listAllFlights().isEmpty());
  }

  private static FlightCreateCommand validCommand(int seats) {
    return new FlightCreateCommand(
        "AC205",
        1,
        2,
        3,
        seats,
        Instant.parse("2026-12-20T17:00:00Z"),
        Instant.parse("2026-12-20T22:00:00Z"),
        49800,
        "CAD");
  }

  private static void assertForbidden(Runnable action) {
    AccessFailure failure = assertThrows(AccessFailure.class, action::run);
    assertEquals(AccessFailure.Code.FORBIDDEN, failure.code());
  }

  private static final class Fixture {
    static final Instant FIXED_NOW = Instant.parse("2026-12-03T06:00:00Z");
    final SessionManager session = new SessionManager();
    final List<FlightDetails> created = new ArrayList<>();
    boolean airlineActive = true;
    boolean routeActive = true;
    boolean aircraftActive = true;
    boolean hasReservationReferences;
    int bookedSeats;
    long version;
    boolean lastItineraryChanged;
    long lastActorId;
    Instant lastChangedAt;
    final FlightAdminService service;

    Fixture() {
      FlightQueryRepository queries =
          new FlightQueryRepository() {
            @Override
            public List<FlightSummary> searchScheduledFlights(FlightSearchCriteria criteria) {
              return created.stream().map(FlightDetails::summary).toList();
            }

            @Override
            public List<FlightDetails> searchFlightSchedules(
                FlightSearchCriteria criteria, FlightScheduleStatus statusFilter) {
              return List.copyOf(created);
            }

            @Override
            public Optional<FlightDetails> findFlightDetailsById(long flightId) {
              return created.stream()
                  .filter(item -> item.summary().flightId() == flightId)
                  .findFirst();
            }
          };
      FlightAdminRepository admin =
          new FlightAdminRepository() {
            @Override
            public List<AirlineOption> findActiveAirlines() {
              return airlineActive ? List.of(airline()) : List.of();
            }

            @Override
            public List<RouteOption> findActiveRoutes() {
              return routeActive ? List.of(route()) : List.of();
            }

            @Override
            public List<AircraftOption> findActiveAircraft() {
              return aircraftActive ? List.of(aircraft()) : List.of();
            }

            @Override
            public Optional<AirlineOption> findAirlineById(long airlineId) {
              return airlineId == 1 ? Optional.of(airline()) : Optional.empty();
            }

            @Override
            public Optional<RouteOption> findRouteById(long routeId) {
              return routeId == 2 ? Optional.of(route()) : Optional.empty();
            }

            @Override
            public Optional<AircraftOption> findAircraftById(long aircraftId) {
              return aircraftId == 3 ? Optional.of(aircraft()) : Optional.empty();
            }

            @Override
            public Optional<FlightEditData> findFlightForEdit(long flightId) {
              return created.stream()
                  .filter(item -> item.summary().flightId() == flightId)
                  .findFirst()
                  .map(
                      details ->
                          new FlightEditData(
                              details, 1, 3, version, bookedSeats, List.of(aircraft())));
            }

            @Override
            public boolean existsFlight(
                long airlineId, String flightNumber, Instant departureAtUtc) {
              return created.stream()
                  .anyMatch(
                      item ->
                          item.summary().flightNumber().equals(flightNumber)
                              && item.summary().departureAtUtc().equals(departureAtUtc));
            }

            @Override
            public boolean existsOtherFlight(
                long excludeFlightId, long airlineId, String flightNumber, Instant departureAtUtc) {
              return created.stream()
                  .anyMatch(
                      item ->
                          item.summary().flightId() != excludeFlightId
                              && item.summary().flightNumber().equals(flightNumber)
                              && item.summary().departureAtUtc().equals(departureAtUtc));
            }

            @Override
            public boolean hasReservationReferences(long flightId) {
              return hasReservationReferences;
            }

            @Override
            public void deleteFlight(long flightId) {
              created.removeIf(item -> item.summary().flightId() == flightId);
            }

            @Override
            public List<AirportOption> findAllAirports() {
              return List.of(
                  new AirportOption("YVR", "Vancouver", ZoneId.of("America/Vancouver")),
                  new AirportOption("YYZ", "Toronto", ZoneId.of("America/Toronto")));
            }

            @Override
            public boolean existsAirport(String airportCode) {
              return "YVR".equals(airportCode) || "YYZ".equals(airportCode);
            }

            @Override
            public List<RouteOption> findAllRoutes() {
              return List.of(route());
            }

            @Override
            public List<AircraftOption> findAllAircraft() {
              return List.of(aircraft());
            }

            @Override
            public boolean existsRoute(String originCode, String destinationCode) {
              return "YVR".equals(originCode) && "YYZ".equals(destinationCode);
            }

            @Override
            public boolean existsAircraftRegistration(
                String registrationCode, Long excludeAircraftId) {
              return "DEMO-YVR-YYZ".equals(registrationCode)
                  && (excludeAircraftId == null || excludeAircraftId != 3L);
            }

            @Override
            public int findMaxScheduledSeatCapacityForAircraft(long aircraftId) {
              return 0;
            }

            @Override
            public RouteOption createRoute(RouteCreateCommand command) {
              return route();
            }

            @Override
            public RouteOption updateRoute(RouteUpdateCommand command) {
              routeActive = command.active();
              return route();
            }

            @Override
            public AircraftOption createAircraft(AircraftCreateCommand command) {
              return aircraft();
            }

            @Override
            public AircraftOption updateAircraft(AircraftUpdateCommand command) {
              aircraftActive = command.active();
              return aircraft();
            }

            @Override
            public FlightDetails createFlight(FlightCreateCommand command) {
              FlightSummary summary =
                  new FlightSummary(
                      created.size() + 1L,
                      command.flightNumber(),
                      "AC",
                      "Air Canada",
                      "YVR",
                      "Vancouver International Airport",
                      ZoneId.of("America/Vancouver"),
                      "YYZ",
                      "Toronto Pearson International Airport",
                      ZoneId.of("America/Toronto"),
                      command.departureAtUtc(),
                      command.arrivalAtUtc(),
                      command.fareMinor(),
                      command.fareCurrency(),
                      command.seatCapacity(),
                      command.seatCapacity());
              FlightDetails details =
                  new FlightDetails(
                      summary,
                      "Boeing 787-9",
                      "DEMO-YVR-YYZ",
                      3_350_000L,
                      FlightScheduleStatus.SCHEDULED);
              created.add(details);
              return details;
            }

            @Override
            public FlightDetails updateFlight(
                FlightUpdateCommand command,
                long actorAccountId,
                boolean itineraryChanged,
                Instant changedAtUtc) {
              lastItineraryChanged = itineraryChanged;
              lastActorId = actorAccountId;
              lastChangedAt = changedAtUtc;
              version++;
              FlightDetails existing =
                  created.stream()
                      .filter(item -> item.summary().flightId() == command.flightId())
                      .findFirst()
                      .orElseThrow();
              FlightSummary old = existing.summary();
              FlightSummary updatedSummary =
                  new FlightSummary(
                      old.flightId(),
                      old.flightNumber(),
                      old.airlineCode(),
                      old.airlineName(),
                      old.originCode(),
                      old.originName(),
                      old.originTimeZone(),
                      old.destinationCode(),
                      old.destinationName(),
                      old.destinationTimeZone(),
                      command.departureAtUtc(),
                      command.arrivalAtUtc(),
                      command.fareMinor(),
                      command.fareCurrency(),
                      command.seatCapacity(),
                      command.seatCapacity() - bookedSeats);
              FlightDetails updated =
                  new FlightDetails(
                      updatedSummary,
                      existing.aircraftModel(),
                      existing.aircraftRegistration(),
                      existing.routeDistanceMeters(),
                      command.status());
              created.replaceAll(
                  item -> item.summary().flightId() == command.flightId() ? updated : item);
              return updated;
            }
          };
      FlightRepositoryScope scope =
          new FlightRepositoryScope() {
            @Override
            public FlightQueryRepository flights() {
              return queries;
            }

            @Override
            public FlightAdminRepository admin() {
              return admin;
            }
          };
      TransactionBoundary<FlightRepositoryScope> transactions =
          new TransactionBoundary<>() {
            @Override
            public <T> T execute(TransactionWork<FlightRepositoryScope, T> work) {
              return work.execute(scope);
            }
          };
      service =
          new FlightAdminService(
              transactions,
              session,
              new AuthorizationPolicy(),
              Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    }

    void login(UserRole role) {
      long attempt = session.beginLoginAttempt();
      session.establishIfCurrent(attempt, new AuthenticatedPrincipal(10, role));
    }

    private AirlineOption airline() {
      return new AirlineOption(1, "AC", "Air Canada", airlineActive);
    }

    private RouteOption route() {
      return new RouteOption(
          2,
          "YVR",
          "Vancouver International Airport",
          ZoneId.of("America/Vancouver"),
          "YYZ",
          "Toronto Pearson International Airport",
          ZoneId.of("America/Toronto"),
          3_350_000L,
          routeActive);
    }

    private AircraftOption aircraft() {
      return new AircraftOption(3, "Boeing 787-9", "DEMO-YVR-YYZ", 200, aircraftActive);
    }
  }
}
