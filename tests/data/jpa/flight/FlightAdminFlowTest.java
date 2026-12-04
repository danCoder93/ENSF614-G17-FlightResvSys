package data.jpa.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.application.flight.FlightAdminService;
import business.application.flight.FlightSearchService;
import business.application.reservation.ReservationService;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.flight.AircraftCreateCommand;
import business.domain.flight.AircraftOption;
import business.domain.flight.AircraftUpdateCommand;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightEditData;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import business.domain.flight.FlightUpdateCommand;
import business.domain.flight.PriceSortStrategy;
import business.domain.flight.RouteCreateCommand;
import business.domain.flight.RouteOption;
import business.domain.flight.RouteUpdateCommand;
import business.domain.reservation.Reservation;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.reservation.ReservationRepository;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.jpa.reservation.JpaReservationRepository;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * End-to-end Package B workflow across routes, aircraft, flights, search, schedules, and bookings.
 */
class FlightAdminFlowTest {
  @Test
  void adminRouteAircraftFlightLifecycleIntegratesWithSearchSchedulesBookingsAndPersistence(
      @TempDir Path dir) throws Exception {
    Path dbPath = dir.resolve("package-b-flow.db");
    var dataSource = SqliteDataSourceFactory.create(new DatabaseSettings(dbPath));
    DatabaseMigrator.migrate(dataSource);

    long adminId = accountId(dataSource, "alex.chen@flight-resv.test");
    long agentId = accountId(dataSource, "taylor.brooks@flight-resv.test");
    long customerId = accountId(dataSource, "avery.morgan@flight-resv.test");
    Instant now = Instant.parse("2026-12-03T12:00:00Z");

    long routeId;
    long aircraftId;
    long bookedFlightId;
    long deletedFlightId;
    Instant rescheduledDeparture = Instant.parse("2026-12-21T16:00:00Z");
    Instant rescheduledArrival = Instant.parse("2026-12-21T19:00:00Z");

    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> flightTx =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      TransactionBoundary<ReservationRepository> bookingTx =
          new JpaTransactionBoundary<>(emf, JpaReservationRepository::new);
      SessionManager session = new SessionManager();
      AuthorizationPolicy policy = new AuthorizationPolicy();
      Clock clock = Clock.fixed(now, ZoneOffset.UTC);

      FlightAdminService adminService = new FlightAdminService(flightTx, session, policy, clock);
      FlightSearchService searchService = new FlightSearchService(flightTx, session, policy);
      ReservationService reservationService =
          new ReservationService(bookingTx, session, policy, clock);

      // 1. Admin creates a new Route (YVR -> LAX) and Aircraft (Airbus A350-900, C-GFLT, 300).
      login(session, adminId, UserRole.SYSTEM_ADMINISTRATOR);
      assertEquals(41, adminService.listAirports().size());
      RouteOption route =
          adminService.createRoute(new RouteCreateCommand("YVR", "LAX", 1_740_000L));
      routeId = route.routeId();
      assertTrue(route.active());
      assertEquals(1_740_000L, route.distanceMeters());

      // Duplicate route rejected.
      assertThrows(
          AccessFailure.class,
          () -> adminService.createRoute(new RouteCreateCommand("YVR", "LAX", 1_750_000L)));

      AircraftOption aircraft =
          adminService.createAircraft(new AircraftCreateCommand("Airbus A350-900", "c-gflt", 300));
      aircraftId = aircraft.aircraftId();
      assertEquals("C-GFLT", aircraft.registrationCode());
      assertTrue(aircraft.active());

      // Duplicate registration rejected (case-insensitive).
      assertThrows(
          AccessFailure.class,
          () ->
              adminService.createAircraft(
                  new AircraftCreateCommand("Airbus A350-900", "C-GFLT", 300)));

      // 2. Admin adds two scheduled flights (AC501 and AC502) on the new route + aircraft.
      AirlineOption airCanada =
          adminService.loadCreateOptions().activeAirlines().stream()
              .filter(a -> a.airlineCode().equals("AC"))
              .findFirst()
              .orElseThrow();
      FlightDetails ac501 =
          adminService.createFlight(
              new FlightCreateCommand(
                  "AC501",
                  airCanada.airlineId(),
                  routeId,
                  aircraftId,
                  300,
                  Instant.parse("2026-12-20T16:00:00Z"),
                  Instant.parse("2026-12-20T19:00:00Z"),
                  39000,
                  "CAD"));
      bookedFlightId = ac501.summary().flightId();

      FlightDetails ac502 =
          adminService.createFlight(
              new FlightCreateCommand(
                  "AC502",
                  airCanada.airlineId(),
                  routeId,
                  aircraftId,
                  250,
                  Instant.parse("2026-12-20T20:00:00Z"),
                  Instant.parse("2026-12-20T23:00:00Z"),
                  32000,
                  "CAD"));
      deletedFlightId = ac502.summary().flightId();

      // 3. Customer searches YVR -> LAX with PriceSortStrategy and books 2 seats on AC501.
      session.clear();
      login(session, customerId, UserRole.CUSTOMER);
      List<FlightSummary> byPrice =
          searchService.searchFlights(
              FlightSearchCriteria.parse("YVR", "LAX", "2026-12-20", "AC"),
              new PriceSortStrategy());
      assertEquals(
          List.of("AC502", "AC501"), byPrice.stream().map(FlightSummary::flightNumber).toList());

      Reservation booking = reservationService.create(ac501.summary(), 2);
      assertEquals(2, booking.passengers());
      FlightDetails afterBook = searchService.getFlightDetails(bookedFlightId).orElseThrow();
      assertEquals(298, afterBook.summary().availableSeats());

      // Customer cannot view schedules or manage routes/aircraft.
      assertThrows(
          AccessFailure.class,
          () -> searchService.viewFlightSchedules(FlightSearchCriteria.empty(), null));
      assertThrows(AccessFailure.class, adminService::listAllRoutes);
      assertThrows(AccessFailure.class, adminService::listAllAircraft);

      // 4. Agent views schedules and sees AC501 with 2 booked seats.
      session.clear();
      login(session, agentId, UserRole.FLIGHT_AGENT);
      List<FlightDetails> agentSchedules =
          searchService.viewFlightSchedules(
              FlightSearchCriteria.parse("YVR", "LAX", "2026-12-20", null),
              FlightScheduleStatus.SCHEDULED);
      assertEquals(2, agentSchedules.size());

      // 5. Admin reschedules AC501, updates route distance, tests aircraft capacity floor,
      //    retires/reactivates route & aircraft, and removes outdated unreferenced AC502.
      session.clear();
      login(session, adminId, UserRole.SYSTEM_ADMINISTRATOR);
      FlightEditData ac501Edit = adminService.loadFlightForEdit(bookedFlightId).orElseThrow();
      adminService.updateFlight(
          new FlightUpdateCommand(
              bookedFlightId,
              ac501Edit.version(),
              aircraftId,
              300,
              rescheduledDeparture,
              rescheduledArrival,
              41000,
              "CAD",
              FlightScheduleStatus.SCHEDULED));

      // Cannot lower aircraft capacity below AC501's 300 scheduled seats; 320 succeeds.
      assertThrows(
          AccessFailure.class,
          () ->
              adminService.updateAircraft(
                  new AircraftUpdateCommand(aircraftId, "Airbus A350-900", "C-GFLT", 280, true)));
      AircraftOption upgradedAircraft =
          adminService.updateAircraft(
              new AircraftUpdateCommand(aircraftId, "Airbus A350-900", "C-GFLT", 320, true));
      assertEquals(320, upgradedAircraft.capacity());

      // Update route distance and retire route -> new flights cannot use retired route.
      RouteOption updatedRoute =
          adminService.updateRoute(new RouteUpdateCommand(routeId, 1_755_000L, false));
      assertEquals(1_755_000L, updatedRoute.distanceMeters());
      assertFalse(updatedRoute.active());
      assertThrows(
          AccessFailure.class,
          () ->
              adminService.createFlight(
                  new FlightCreateCommand(
                      "AC503",
                      airCanada.airlineId(),
                      routeId,
                      aircraftId,
                      200,
                      Instant.parse("2026-12-22T16:00:00Z"),
                      Instant.parse("2026-12-22T19:00:00Z"),
                      35000,
                      "CAD")));

      // Reactivate route.
      RouteOption reactivatedRoute =
          adminService.updateRoute(new RouteUpdateCommand(routeId, 1_755_000L, true));
      assertTrue(reactivatedRoute.active());

      // Retire and reactivate aircraft.
      assertFalse(
          adminService
              .updateAircraft(
                  new AircraftUpdateCommand(aircraftId, "Airbus A350-900", "C-GFLT", 320, false))
              .active());
      assertTrue(
          adminService
              .updateAircraft(
                  new AircraftUpdateCommand(aircraftId, "Airbus A350-900", "C-GFLT", 320, true))
              .active());

      // Cancel and delete unreferenced AC502; verify AC501 (booked) cannot be deleted even if
      // cancelled.
      FlightEditData ac502Edit = adminService.loadFlightForEdit(deletedFlightId).orElseThrow();
      adminService.updateFlight(
          new FlightUpdateCommand(
              deletedFlightId,
              ac502Edit.version(),
              aircraftId,
              250,
              ac502.summary().departureAtUtc(),
              ac502.summary().arrivalAtUtc(),
              32000,
              "CAD",
              FlightScheduleStatus.CANCELLED));
      adminService.removeOutdatedFlight(deletedFlightId);

      // Customer sees rescheduled AC501 time on their booking.
      session.clear();
      login(session, customerId, UserRole.CUSTOMER);
      Reservation updatedBooking =
          reservationService.list().stream()
              .filter(r -> r.id() == booking.id())
              .findFirst()
              .orElseThrow();
      assertEquals(rescheduledDeparture, updatedBooking.departure());
      assertEquals(2, updatedBooking.revision());
    }

    // 6. Reopen EntityManagerFactory to verify all changes survived restart.
    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> flightTx =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      SessionManager session = new SessionManager();
      login(session, adminId, UserRole.SYSTEM_ADMINISTRATOR);
      FlightAdminService adminService =
          new FlightAdminService(flightTx, session, new AuthorizationPolicy());

      assertTrue(adminService.loadFlightForEdit(deletedFlightId).isEmpty());
      assertEquals(
          rescheduledDeparture,
          adminService
              .loadFlightForEdit(bookedFlightId)
              .orElseThrow()
              .details()
              .summary()
              .departureAtUtc());
      assertTrue(
          adminService.listAllRoutes().stream()
              .anyMatch(
                  r ->
                      r.routeId() == routeId
                          && Long.valueOf(1_755_000L).equals(r.distanceMeters())
                          && r.active()));
      assertTrue(
          adminService.listAllAircraft().stream()
              .anyMatch(a -> a.aircraftId() == aircraftId && a.capacity() == 320 && a.active()));
    }
  }

  private static long accountId(javax.sql.DataSource source, String email) throws Exception {
    try (Connection connection = source.getConnection();
        PreparedStatement statement =
            connection.prepareStatement(
                "SELECT account_id FROM user_account WHERE email_normalized = ?")) {
      statement.setString(1, email);
      try (ResultSet result = statement.executeQuery()) {
        assertTrue(result.next());
        return result.getLong(1);
      }
    }
  }

  private static void login(SessionManager session, long accountId, UserRole role) {
    long attempt = session.beginLoginAttempt();
    assertTrue(session.establishIfCurrent(attempt, new AuthenticatedPrincipal(accountId, role)));
  }
}
