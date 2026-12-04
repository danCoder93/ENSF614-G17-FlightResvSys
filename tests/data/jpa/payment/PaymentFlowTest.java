package data.jpa.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.application.payment.PaymentService;
import business.application.payment.SimulatedPaymentGateway;
import business.application.reservation.ReservationService;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.payment.CardDetails;
import business.domain.payment.PaymentRecord;
import business.domain.reservation.Reservation;
import business.interfaces.payment.PaymentGateway;
import business.interfaces.payment.PaymentRepository;
import business.interfaces.reservation.ReservationRepository;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.jpa.entity.FlightEntity;
import data.jpa.entity.FlightStatus;
import data.jpa.reservation.JpaReservationRepository;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Exercises payment against the real schema, seed data and adapters in a throwaway database. */
class PaymentFlowTest {
  private static final CardDetails GOOD =
      new CardDetails("Sam Rivera", "4242424242424242", YearMonth.of(2030, 1), "123");
  private static final CardDetails DECLINED =
      new CardDetails("Sam Rivera", "4000000000000002", YearMonth.of(2030, 1), "123");

  @Test
  void declineThenSuccessConfirmsBookingAndPersists(@TempDir Path directory) throws Exception {
    var source =
        SqliteDataSourceFactory.create(new DatabaseSettings(directory.resolve("payment.db")));
    DatabaseMigrator.migrate(source);
    var session = new SessionManager();
    var clock = Clock.fixed(Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC);
    long sam = account(source, "sam.rivera@flight-resv.test");
    long avery = account(source, "avery.morgan@flight-resv.test");
    long agent = account(source, "taylor.brooks@flight-resv.test");
    long bookingId;
    try (var emf = JpaBootstrap.createEntityManagerFactory(source)) {
      var reservationTx =
          new JpaTransactionBoundary<ReservationRepository>(emf, JpaReservationRepository::new);
      var reservations =
          new ReservationService(reservationTx, session, new AuthorizationPolicy(), clock);
      var payments =
          new PaymentService(
              new JpaTransactionBoundary<PaymentRepository>(emf, JpaPaymentRepository::new),
              new SimulatedPaymentGateway(),
              session,
              new AuthorizationPolicy(),
              clock);

      login(session, sam, UserRole.CUSTOMER);
      var pending =
          reservations.list().stream()
              .filter(r -> r.status() == Reservation.Status.PENDING_PAYMENT)
              .findFirst()
              .orElseThrow();
      bookingId = pending.id();

      var declined = payments.pay(pending.id(), pending.revision(), DECLINED);
      assertFalse(declined.approved());
      assertEquals(PaymentRecord.Status.FAILED, declined.payment().status());
      assertEquals(Reservation.Status.PENDING_PAYMENT, declined.reservation().status());
      assertEquals(pending.revision(), declined.reservation().revision());

      var paid = payments.pay(pending.id(), pending.revision(), GOOD);
      assertTrue(paid.approved());
      assertEquals(PaymentRecord.Status.SUCCEEDED, paid.payment().status());
      assertEquals(pending.totalMinor(), paid.payment().amountMinor());
      assertEquals(pending.currency(), paid.payment().currency());
      assertEquals(Reservation.Status.CONFIRMED, paid.reservation().status());
      assertEquals(pending.revision() + 1, paid.reservation().revision());

      // The seeded pending attempt was closed, then decline and success were recorded.
      var attempts = payments.payments(pending.id());
      assertEquals(PaymentRecord.Status.SUCCEEDED, attempts.get(0).status());
      assertTrue(attempts.stream().noneMatch(a -> a.status() == PaymentRecord.Status.PENDING));
      assertEquals(
          1, attempts.stream().filter(a -> a.status() == PaymentRecord.Status.SUCCEEDED).count());
      assertEquals("CONFIRMED", reservations.history(pending.id()).getLast().action());

      // Already paid, and a stale screen cannot pay again.
      assertThrows(
          AccessFailure.class,
          () -> payments.pay(pending.id(), paid.reservation().revision(), GOOD));
      assertThrows(AccessFailure.class, () -> payments.pay(pending.id(), pending.revision(), GOOD));

      // A cancelled booking cannot be paid.
      var flight =
          reservationTx.execute(
              repo ->
                  repo.scheduledFlights().stream()
                      .filter(f -> f.flightNumber().equals("CX450"))
                      .findFirst()
                      .orElseThrow());
      var created = reservations.create(flight, 1);
      var cancelled = reservations.cancel(created.id(), created.revision());
      assertThrows(
          AccessFailure.class, () -> payments.pay(created.id(), cancelled.revision(), GOOD));

      // Other customers and staff cannot pay or read another customer's payments.
      login(session, avery, UserRole.CUSTOMER);
      assertThrows(AccessFailure.class, () -> payments.pay(pending.id(), pending.revision(), GOOD));
      assertThrows(AccessFailure.class, () -> payments.payments(pending.id()));
      login(session, agent, UserRole.FLIGHT_AGENT);
      assertThrows(AccessFailure.class, () -> payments.pay(pending.id(), pending.revision(), GOOD));
      assertEquals(attempts.size(), payments.payments(pending.id()).size());
    }
    // Reopening proves the payment, confirmation and revision were committed together.
    try (var emf = JpaBootstrap.createEntityManagerFactory(source)) {
      var reservations =
          new ReservationService(
              new JpaTransactionBoundary<ReservationRepository>(emf, JpaReservationRepository::new),
              session,
              new AuthorizationPolicy(),
              clock);
      login(session, sam, UserRole.CUSTOMER);
      assertTrue(
          reservations.list().stream()
              .anyMatch(r -> r.id() == bookingId && r.status() == Reservation.Status.CONFIRMED));
      List<String> actions = reservations.history(bookingId).stream().map(r -> r.action()).toList();
      assertEquals("CONFIRMED", actions.getLast());
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void cannotConfirmPaymentForCancelledFlight(boolean cancelDuringPayment, @TempDir Path directory)
      throws Exception {
    var source =
        SqliteDataSourceFactory.create(new DatabaseSettings(directory.resolve("payment.db")));
    DatabaseMigrator.migrate(source);
    var session = new SessionManager();
    login(session, account(source, "sam.rivera@flight-resv.test"), UserRole.CUSTOMER);
    var clock = Clock.fixed(Instant.parse("2026-12-02T12:00:00Z"), ZoneOffset.UTC);
    var authorization = new AuthorizationPolicy();
    try (var emf = JpaBootstrap.createEntityManagerFactory(source)) {
      var reservations =
          new ReservationService(
              new JpaTransactionBoundary<ReservationRepository>(emf, JpaReservationRepository::new),
              session,
              authorization,
              clock);
      var pending = reservations.list().getFirst();
      Runnable cancelFlight =
          () ->
              emf.runInTransaction(
                  em ->
                      em.find(FlightEntity.class, pending.flightId())
                          .setFlightStatus(FlightStatus.CANCELLED));
      var payments =
          new PaymentService(
              new JpaTransactionBoundary<PaymentRepository>(emf, JpaPaymentRepository::new),
              (card, amount, currency, key) -> {
                assertTrue(cancelDuringPayment, "A cancelled flight must not reach the gateway");
                cancelFlight.run();
                return PaymentGateway.Outcome.approve();
              },
              session,
              authorization,
              clock);
      var before = payments.payments(pending.id());
      if (!cancelDuringPayment) {
        cancelFlight.run();
      }

      var failure =
          assertThrows(
              AccessFailure.class, () -> payments.pay(pending.id(), pending.revision(), GOOD));
      assertEquals(
          cancelDuringPayment ? AccessFailure.Code.STALE_EDIT : AccessFailure.Code.VALIDATION,
          failure.code());
      var attempts = payments.payments(pending.id());
      if (cancelDuringPayment) {
        assertEquals(before.size() + 1, attempts.size());
        assertEquals(PaymentRecord.Status.FAILED, attempts.getFirst().status());
      } else {
        assertEquals(before, attempts);
      }
      assertEquals(Reservation.Status.PENDING_PAYMENT, reservations.list().getFirst().status());
      assertEquals(pending.revision(), reservations.list().getFirst().revision());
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

  private static void login(SessionManager session, long id, UserRole role) {
    session.clear();
    assertTrue(
        session.establishIfCurrent(
            session.beginLoginAttempt(), new AuthenticatedPrincipal(id, role)));
  }
}
