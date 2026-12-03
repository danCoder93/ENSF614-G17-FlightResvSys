package business.application.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.application.access.SessionManager;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightReferenceData;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import business.domain.flight.RouteOption;
import business.interfaces.flight.FlightAdminRepository;
import business.interfaces.flight.FlightQueryRepository;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FlightAdminServiceTest {
  @Test
  void rejectsUnauthenticatedCustomerAndAgentAccess() {
    FlightCreateCommand command = validCommand(180);

    // Logged out
    Fixture loggedOut = new Fixture();
    assertForbidden(loggedOut.service::listAllFlights);
    assertForbidden(loggedOut.service::loadCreateOptions);
    assertForbidden(() -> loggedOut.service.createFlight(command));

    // Customer & Flight Agent
    for (UserRole role : List.of(UserRole.CUSTOMER, UserRole.FLIGHT_AGENT)) {
      Fixture fixture = new Fixture();
      fixture.login(role);
      assertForbidden(fixture.service::listAllFlights);
      assertForbidden(fixture.service::loadCreateOptions);
      assertForbidden(() -> fixture.service.createFlight(command));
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

    // Seat capacity exceeding aircraft capacity (200) fails validation.
    AccessFailure overCapacity =
        assertThrows(AccessFailure.class, () -> fixture.service.createFlight(validCommand(201)));
    assertEquals(AccessFailure.Code.VALIDATION, overCapacity.code());

    // Valid creation succeeds.
    FlightDetails created = fixture.service.createFlight(validCommand(180));
    assertEquals("AC205", created.summary().flightNumber());
    assertEquals(180, created.summary().availableSeats());
    assertEquals(1, fixture.service.listAllFlights().size());

    // Duplicate (airline, flightNumber, departureAtUtc) fails validation.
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
    final SessionManager session = new SessionManager();
    final List<FlightDetails> created = new ArrayList<>();
    boolean airlineActive = true;
    boolean routeActive = true;
    boolean aircraftActive = true;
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
            public boolean existsFlight(
                long airlineId, String flightNumber, Instant departureAtUtc) {
              return created.stream()
                  .anyMatch(
                      item ->
                          item.summary().flightNumber().equals(flightNumber)
                              && item.summary().departureAtUtc().equals(departureAtUtc));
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
      service = new FlightAdminService(transactions, session, new AuthorizationPolicy());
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
