package data.jpa.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.application.flight.FlightAdminService;
import business.application.reservation.ReservationService;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightEditData;
import business.domain.flight.FlightReferenceData;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import business.domain.flight.FlightUpdateCommand;
import business.domain.flight.RouteOption;
import business.domain.reservation.Reservation;
import business.domain.reservation.ReservationRevision;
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

class JpaFlightAdminRepositoryTest {
  @Test
  void loadsActiveReferenceOptionsAndPersistsNewFlightAcrossRestarts(@TempDir Path dir)
      throws Exception {
    Path dbPath = dir.resolve("admin-flights.db");
    var dataSource = SqliteDataSourceFactory.create(new DatabaseSettings(dbPath));
    DatabaseMigrator.migrate(dataSource);

    try (Connection connection = dataSource.getConnection();
        PreparedStatement retireRoute =
            connection.prepareStatement(
                "UPDATE route SET route_status = 'RETIRED' "
                    + "WHERE origin_airport_code = 'BCN' AND destination_airport_code = 'PMI'");
        PreparedStatement deactivateAirline =
            connection.prepareStatement(
                "UPDATE airline SET active = 0 WHERE airline_code = 'VY'")) {
      assertEquals(1, retireRoute.executeUpdate());
      assertEquals(1, deactivateAirline.executeUpdate());
    }

    long createdFlightId;
    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> transactions =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      SessionManager session = new SessionManager();
      login(
          session,
          accountId(dataSource, "alex.chen@flight-resv.test"),
          UserRole.SYSTEM_ADMINISTRATOR);
      FlightAdminService adminService =
          new FlightAdminService(transactions, session, new AuthorizationPolicy());

      FlightReferenceData referenceData = adminService.loadCreateOptions();
      assertEquals(20, referenceData.activeAirlines().size());
      assertEquals(53, referenceData.activeRoutes().size());
      assertEquals(27, referenceData.activeAircraft().size());
      assertTrue(
          referenceData.activeAirlines().stream().noneMatch(a -> a.airlineCode().equals("VY")));

      AirlineOption airCanada =
          referenceData.activeAirlines().stream()
              .filter(a -> a.airlineCode().equals("AC"))
              .findFirst()
              .orElseThrow();
      RouteOption yvrYyz =
          referenceData.activeRoutes().stream()
              .filter(r -> r.originCode().equals("YVR") && r.destinationCode().equals("YYZ"))
              .findFirst()
              .orElseThrow();
      AircraftOption aircraft =
          referenceData.activeAircraft().stream()
              .filter(a -> "DEMO-YVR-YYZ".equals(a.registrationCode()))
              .findFirst()
              .orElseThrow();

      Instant departure = Instant.parse("2026-12-20T17:00:00Z");
      Instant arrival = Instant.parse("2026-12-20T23:00:00Z");
      FlightCreateCommand command =
          new FlightCreateCommand(
              "AC999",
              airCanada.airlineId(),
              yvrYyz.routeId(),
              aircraft.aircraftId(),
              250,
              departure,
              arrival,
              51500,
              "CAD");

      boolean existsBefore =
          transactions.execute(
              scope -> scope.admin().existsFlight(airCanada.airlineId(), "AC999", departure));
      assertFalse(existsBefore);

      FlightDetails created = adminService.createFlight(command);
      createdFlightId = created.summary().flightId();
      assertEquals("AC999", created.summary().flightNumber());
      assertEquals(250, created.summary().seatCapacity());
      assertEquals(250, created.summary().availableSeats());
      assertEquals(FlightScheduleStatus.SCHEDULED, created.status());

      boolean existsAfter =
          transactions.execute(
              scope -> scope.admin().existsFlight(airCanada.airlineId(), "AC999", departure));
      assertTrue(existsAfter);
    }

    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> transactions =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      List<FlightSummary> found =
          transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchScheduledFlights(
                          FlightSearchCriteria.parse("YVR", "YYZ", "2026-12-20", "AC")));
      assertEquals(1, found.size());
      assertEquals(createdFlightId, found.getFirst().flightId());
      assertEquals("AC999", found.getFirst().flightNumber());
      assertEquals(51500, found.getFirst().fareMinor());
    }
  }

  @Test
  void reschedulingFlightAppendsRevisionSnapshotForActiveReservationsOnly(@TempDir Path dir)
      throws Exception {
    Path dbPath = dir.resolve("admin-reschedule.db");
    var dataSource = SqliteDataSourceFactory.create(new DatabaseSettings(dbPath));
    DatabaseMigrator.migrate(dataSource);

    long adminId = accountId(dataSource, "alex.chen@flight-resv.test");
    long samId = accountId(dataSource, "sam.rivera@flight-resv.test");
    long jordanId = accountId(dataSource, "jordan.kim@flight-resv.test");
    Instant rescheduleTime = Instant.parse("2026-12-03T10:00:00Z");
    Instant newAcDeparture = Instant.parse("2026-12-16T16:00:00Z");
    Instant newAcArrival = Instant.parse("2026-12-16T22:00:00Z");

    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> flightTx =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      TransactionBoundary<ReservationRepository> bookingTx =
          new JpaTransactionBoundary<>(emf, JpaReservationRepository::new);
      SessionManager session = new SessionManager();
      AuthorizationPolicy policy = new AuthorizationPolicy();
      Clock fixedClock = Clock.fixed(rescheduleTime, ZoneOffset.UTC);
      FlightAdminService adminService =
          new FlightAdminService(flightTx, session, policy, fixedClock);
      ReservationService reservationService =
          new ReservationService(bookingTx, session, policy, fixedClock);

      // Admin reschedules AC112 (Sam Rivera has 1 active PENDING_PAYMENT booking) and CX450
      // (Jordan Kim has 1 CANCELLED booking).
      login(session, adminId, UserRole.SYSTEM_ADMINISTRATOR);
      List<FlightDetails> all = adminService.listAllFlights();
      long ac112Id = findFlightId(all, "AC112");
      long cx450Id = findFlightId(all, "CX450");

      FlightEditData acEdit = adminService.loadFlightForEdit(ac112Id).orElseThrow();
      assertEquals(1, acEdit.bookedSeats());

      // Attempting to reduce DL1021 (2 booked seats) below 2 fails validation.
      long dl1021Id = findFlightId(all, "DL1021");
      FlightEditData dlEdit = adminService.loadFlightForEdit(dl1021Id).orElseThrow();
      assertEquals(2, dlEdit.bookedSeats());
      assertThrows(
          AccessFailure.class,
          () ->
              adminService.updateFlight(
                  new FlightUpdateCommand(
                      dl1021Id,
                      dlEdit.version(),
                      dlEdit.aircraftId(),
                      1,
                      dlEdit.details().summary().departureAtUtc(),
                      dlEdit.details().summary().arrivalAtUtc(),
                      dlEdit.details().summary().fareMinor(),
                      dlEdit.details().summary().fareCurrency(),
                      dlEdit.details().status())));

      // Reschedule AC112 and adjust fare & capacity.
      FlightDetails updatedAc =
          adminService.updateFlight(
              new FlightUpdateCommand(
                  ac112Id,
                  acEdit.version(),
                  acEdit.aircraftId(),
                  260,
                  newAcDeparture,
                  newAcArrival,
                  53500,
                  "CAD",
                  FlightScheduleStatus.SCHEDULED));
      assertEquals(newAcDeparture, updatedAc.summary().departureAtUtc());
      assertEquals(53500, updatedAc.summary().fareMinor());
      assertEquals(259, updatedAc.summary().availableSeats());

      // Reschedule CX450 (only has a cancelled booking).
      FlightEditData cxEdit = adminService.loadFlightForEdit(cx450Id).orElseThrow();
      assertEquals(0, cxEdit.bookedSeats());
      adminService.updateFlight(
          new FlightUpdateCommand(
              cx450Id,
              cxEdit.version(),
              cxEdit.aircraftId(),
              cxEdit.details().summary().seatCapacity(),
              Instant.parse("2026-12-16T01:00:00Z"),
              Instant.parse("2026-12-16T03:00:00Z"),
              cxEdit.details().summary().fareMinor(),
              cxEdit.details().summary().fareCurrency(),
              FlightScheduleStatus.SCHEDULED));

      // Verify Package C ReservationService sees the updated departure and appended history!
      session.clear();
      login(session, samId, UserRole.CUSTOMER);
      List<Reservation> samBookings = reservationService.list();
      assertEquals(1, samBookings.size());
      Reservation samBooking = samBookings.getFirst();
      assertEquals(newAcDeparture, samBooking.departure());
      assertEquals(2, samBooking.revision());
      List<ReservationRevision> samHistory = reservationService.history(samBooking.id());
      assertEquals(2, samHistory.size());
      assertEquals("MODIFIED", samHistory.get(1).action());
      assertEquals(newAcDeparture, samHistory.get(1).departure());

      // Cancelled booking on CX450 keeps its historical snapshot unchanged (still 2 revisions).
      session.clear();
      login(session, jordanId, UserRole.CUSTOMER);
      Reservation jordanBooking = reservationService.list().getFirst();
      assertEquals(2, jordanBooking.revision());
      assertEquals(Instant.parse("2026-12-15T01:00:00Z"), jordanBooking.departure());
    }
  }

  @Test
  void removesOutdatedUnreferencedFlightAndProtectsFlightsWithReservationOrRevisionHistory(
      @TempDir Path dir) throws Exception {
    Path dbPath = dir.resolve("admin-remove.db");
    var dataSource = SqliteDataSourceFactory.create(new DatabaseSettings(dbPath));
    DatabaseMigrator.migrate(dataSource);

    long adminId = accountId(dataSource, "alex.chen@flight-resv.test");
    long agentId = accountId(dataSource, "taylor.brooks@flight-resv.test");
    Instant now = Instant.parse("2026-12-03T12:00:00Z");

    long removedFlightId;
    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> flightTx =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      TransactionBoundary<ReservationRepository> bookingTx =
          new JpaTransactionBoundary<>(emf, JpaReservationRepository::new);
      SessionManager session = new SessionManager();
      AuthorizationPolicy policy = new AuthorizationPolicy();
      Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);
      FlightAdminService adminService =
          new FlightAdminService(flightTx, session, policy, fixedClock);
      ReservationService reservationService =
          new ReservationService(bookingTx, session, policy, fixedClock);

      login(session, adminId, UserRole.SYSTEM_ADMINISTRATOR);
      List<FlightDetails> all = adminService.listAllFlights();
      long unreferencedId = findFlightId(all, "AC113");
      long cx450Id = findFlightId(all, "CX450");
      long ac112Id = findFlightId(all, "AC112");

      // Upcoming scheduled flight AC113 cannot be removed yet.
      assertThrows(AccessFailure.class, () -> adminService.removeOutdatedFlight(unreferencedId));

      // Cancel AC113 (no reservations) -> now removal succeeds!
      FlightEditData ac113Edit = adminService.loadFlightForEdit(unreferencedId).orElseThrow();
      adminService.updateFlight(
          new FlightUpdateCommand(
              unreferencedId,
              ac113Edit.version(),
              ac113Edit.aircraftId(),
              ac113Edit.details().summary().seatCapacity(),
              ac113Edit.details().summary().departureAtUtc(),
              ac113Edit.details().summary().arrivalAtUtc(),
              ac113Edit.details().summary().fareMinor(),
              ac113Edit.details().summary().fareCurrency(),
              FlightScheduleStatus.CANCELLED));
      FlightDetails removed = adminService.removeOutdatedFlight(unreferencedId);
      removedFlightId = removed.summary().flightId();
      assertEquals("AC113", removed.summary().flightNumber());
      assertTrue(adminService.loadFlightForEdit(removedFlightId).isEmpty());

      // Cancel CX450 (has cancelled reservation history) -> deletion must be blocked safely.
      FlightEditData cxEdit = adminService.loadFlightForEdit(cx450Id).orElseThrow();
      adminService.updateFlight(
          new FlightUpdateCommand(
              cx450Id,
              cxEdit.version(),
              cxEdit.aircraftId(),
              cxEdit.details().summary().seatCapacity(),
              cxEdit.details().summary().departureAtUtc(),
              cxEdit.details().summary().arrivalAtUtc(),
              cxEdit.details().summary().fareMinor(),
              cxEdit.details().summary().fareCurrency(),
              FlightScheduleStatus.CANCELLED));
      AccessFailure cxBlocked =
          assertThrows(AccessFailure.class, () -> adminService.removeOutdatedFlight(cx450Id));
      assertEquals(AccessFailure.Code.VALIDATION, cxBlocked.code());
      assertTrue(adminService.loadFlightForEdit(cx450Id).isPresent());

      // Move Sam Rivera's booking off AC112 onto another flight, then cancel AC112:
      // AC112 has NO current reservation rows, ONLY reservation_revision history -> still blocked!
      session.clear();
      login(session, agentId, UserRole.FLIGHT_AGENT);
      Reservation samBooking =
          reservationService.list().stream()
              .filter(r -> r.flightId() == ac112Id)
              .findFirst()
              .orElseThrow();
      FlightSummary replacement =
          reservationService.replacementFlights().stream()
              .filter(f -> f.flightNumber().equals("AA1"))
              .findFirst()
              .orElseThrow();
      reservationService.modify(samBooking.id(), samBooking.revision(), replacement, 1);

      session.clear();
      login(session, adminId, UserRole.SYSTEM_ADMINISTRATOR);
      FlightEditData ac112Edit = adminService.loadFlightForEdit(ac112Id).orElseThrow();
      assertEquals(0, ac112Edit.bookedSeats());
      adminService.updateFlight(
          new FlightUpdateCommand(
              ac112Id,
              ac112Edit.version(),
              ac112Edit.aircraftId(),
              ac112Edit.details().summary().seatCapacity(),
              ac112Edit.details().summary().departureAtUtc(),
              ac112Edit.details().summary().arrivalAtUtc(),
              ac112Edit.details().summary().fareMinor(),
              ac112Edit.details().summary().fareCurrency(),
              FlightScheduleStatus.CANCELLED));
      AccessFailure revisionBlocked =
          assertThrows(AccessFailure.class, () -> adminService.removeOutdatedFlight(ac112Id));
      assertEquals(AccessFailure.Code.VALIDATION, revisionBlocked.code());
      assertTrue(adminService.loadFlightForEdit(ac112Id).isPresent());
    }

    // Reopen database and confirm AC113 stayed deleted.
    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> flightTx =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      assertTrue(
          flightTx.execute(scope -> scope.admin().findFlightForEdit(removedFlightId)).isEmpty());
    }
  }

  private static long findFlightId(List<FlightDetails> flights, String flightNumber) {
    return flights.stream()
        .filter(item -> item.summary().flightNumber().equals(flightNumber))
        .findFirst()
        .orElseThrow()
        .summary()
        .flightId();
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
