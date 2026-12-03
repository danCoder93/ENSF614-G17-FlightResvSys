package data.jpa.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.application.reservation.ReservationService;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.flight.FlightSummary;
import business.domain.reservation.Reservation;
import business.interfaces.reservation.ReservationRepository;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises the real schema and adapter without touching a developer's database. */
class ReservationFlowTest {
  @Test
  void createModifyCancelAndRetainHistory(@TempDir Path directory) throws Exception {
    var source =
        SqliteDataSourceFactory.create(new DatabaseSettings(directory.resolve("booking.db")));
    DatabaseMigrator.migrate(source);
    var session = new SessionManager();
    var clock = Clock.fixed(Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC);
    long avery = account(source, "avery.morgan@flight-resv.test");
    long sam = account(source, "sam.rivera@flight-resv.test");
    long agent = account(source, "taylor.brooks@flight-resv.test");
    long admin = account(source, "alex.chen@flight-resv.test");
    long id;
    try (var emf = JpaBootstrap.createEntityManagerFactory(source)) {
      var tx =
          new JpaTransactionBoundary<ReservationRepository>(emf, JpaReservationRepository::new);
      var service = new ReservationService(tx, session, new AuthorizationPolicy(), clock);
      var original = flight(tx, "AC112");
      var target = flight(tx, "CX450");
      login(session, avery, UserRole.CUSTOMER);
      assertThrows(AccessFailure.class, () -> service.create(original, 0));
      assertThrows(
          AccessFailure.class, () -> service.create(original, original.availableSeats() + 1));
      var created = service.create(original, 2);
      id = created.id();
      assertEquals(Reservation.Status.PENDING_PAYMENT, created.status());
      assertEquals(original.fareMinor() * 2, created.totalMinor());
      assertEquals(1, created.revision());
      assertEquals(original.availableSeats() - 2, flight(tx, "AC112").availableSeats());
      assertTrue(service.list().stream().allMatch(r -> r.ownerAccountId() == avery));
      assertThrows(AccessFailure.class, () -> service.modify(created.id(), 1, target, 1));

      login(session, sam, UserRole.CUSTOMER);
      assertThrows(AccessFailure.class, () -> service.cancel(created.id(), 1));
      assertThrows(AccessFailure.class, () -> service.history(created.id()));
      assertTrue(service.list().stream().noneMatch(r -> r.id() == created.id()));

      login(session, admin, UserRole.SYSTEM_ADMINISTRATOR);
      assertThrows(AccessFailure.class, () -> service.modify(created.id(), 1, target, 1));
      assertThrows(AccessFailure.class, service::list);
      login(session, agent, UserRole.FLIGHT_AGENT);
      assertThrows(AccessFailure.class, () -> service.create(target, 1));
      assertThrows(AccessFailure.class, () -> service.cancel(created.id(), 1));
      assertTrue(service.list().stream().anyMatch(r -> r.id() == created.id()));
      var paid =
          service.list().stream()
              .filter(r -> r.status() == Reservation.Status.CONFIRMED)
              .findFirst()
              .orElseThrow();
      assertThrows(
          AccessFailure.class, () -> service.modify(paid.id(), paid.revision(), target, 1));
      assertEquals(
          paid.revision(),
          service.list().stream()
              .filter(r -> r.id() == paid.id())
              .findFirst()
              .orElseThrow()
              .revision());
      // A change on the same flight returns the booking's own seats to the capacity calculation.
      var resized = service.modify(created.id(), 1, flight(tx, "AC112"), 3);
      assertEquals(2, resized.revision());
      var moved = service.modify(created.id(), 2, target, 1);
      assertEquals(3, moved.revision());
      assertEquals(target.flightId(), moved.flightId());
      assertEquals(created.confirmationCode(), moved.confirmationCode());
      assertEquals(target.fareMinor(), moved.totalMinor());
      assertEquals(original.availableSeats(), flight(tx, "AC112").availableSeats());
      assertEquals(target.availableSeats() - 1, flight(tx, "CX450").availableSeats());
      assertThrows(AccessFailure.class, () -> service.modify(created.id(), 1, target, 2));

      login(session, avery, UserRole.CUSTOMER);
      var cancelled = service.cancel(created.id(), moved.revision());
      assertEquals(Reservation.Status.CANCELLED, cancelled.status());
      assertEquals(target.availableSeats(), flight(tx, "CX450").availableSeats());
      assertThrows(AccessFailure.class, () -> service.cancel(created.id(), cancelled.revision()));
      assertEquals(
          List.of("CREATED", "MODIFIED", "MODIFIED", "CANCELLED"),
          service.history(created.id()).stream().map(r -> r.action()).toList());
    }
    // Reopening the shared factory proves that records were committed, not held in memory.
    try (var emf = JpaBootstrap.createEntityManagerFactory(source)) {
      var tx =
          new JpaTransactionBoundary<ReservationRepository>(emf, JpaReservationRepository::new);
      var service = new ReservationService(tx, session, new AuthorizationPolicy(), clock);
      assertEquals(4, service.history(id).size());
      assertTrue(
          service.list().stream()
              .anyMatch(r -> r.id() == id && r.status() == Reservation.Status.CANCELLED));
    }
  }

  private static long account(javax.sql.DataSource source, String email) throws Exception {
    try (var connection = source.getConnection();
        var statement =
            connection.prepareStatement(
                "SELECT account_id FROM user_account WHERE email_normalized = ?")) {
      statement.setString(1, email);
      try (var result = statement.executeQuery()) {
        assertTrue(result.next());
        return result.getLong(1);
      }
    }
  }

  private static FlightSummary flight(
      JpaTransactionBoundary<ReservationRepository> tx, String number) {
    return tx.execute(
        repo ->
            repo.scheduledFlights().stream()
                .filter(f -> f.flightNumber().equals(number))
                .findFirst()
                .orElseThrow());
  }

  private static void login(SessionManager session, long id, UserRole role) {
    session.clear();
    assertTrue(
        session.establishIfCurrent(
            session.beginLoginAttempt(), new AuthenticatedPrincipal(id, role)));
  }
}
