package business.application.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.payment.CardDetails;
import business.domain.payment.PaymentRecord;
import business.domain.reservation.Reservation;
import business.interfaces.payment.PaymentGateway;
import business.interfaces.payment.PaymentRepository;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaymentServiceTest {
  private static final long OWNER = 10;
  private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");
  private static final CardDetails GOOD =
      new CardDetails("Avery Morgan", "4242424242424242", YearMonth.of(2030, 1), "123");
  private static final CardDetails DECLINED =
      new CardDetails("Avery Morgan", "4000000000000002", YearMonth.of(2030, 1), "123");
  private static final CardDetails NO_FUNDS =
      new CardDetails("Avery Morgan", "4000000000009995", YearMonth.of(2030, 1), "123");

  private final SessionManager session = new SessionManager();
  private FakeRepository repo;
  private PaymentGateway gateway;
  private PaymentService service;

  @BeforeEach
  void setUp() {
    repo = new FakeRepository(booking(Reservation.Status.PENDING_PAYMENT, 1));
    gateway = new SimulatedPaymentGateway();
    service = newService(gateway);
    login(OWNER, UserRole.CUSTOMER);
  }

  @Test
  void approvedPaymentConfirmsBookingAndRecordsAttempt() {
    var receipt = service.pay(1, 1, GOOD);

    assertTrue(receipt.approved());
    assertEquals(Reservation.Status.CONFIRMED, receipt.reservation().status());
    assertEquals(2, receipt.reservation().revision());
    assertEquals(PaymentRecord.Status.SUCCEEDED, receipt.payment().status());
    assertEquals(1, receipt.payment().pricedRevision());
    assertEquals(20000, receipt.payment().amountMinor());
    assertEquals("CAD", receipt.payment().currency());
    assertEquals(PaymentService.METHOD, receipt.payment().method());
    assertNotNull(receipt.payment().completedAt());
    assertEquals(1, repo.confirmations);
  }

  @Test
  void declinedCardLeavesBookingPendingAndKeepsFailedAttempt() {
    var receipt = service.pay(1, 1, DECLINED);

    assertFalse(receipt.approved());
    assertEquals(PaymentRecord.Status.FAILED, receipt.payment().status());
    assertEquals(Reservation.Status.PENDING_PAYMENT, receipt.reservation().status());
    assertEquals(1, receipt.reservation().revision());
    assertTrue(receipt.message().contains("declined"));
    assertEquals(0, repo.confirmations);

    var retry = service.pay(1, 1, GOOD);
    assertTrue(retry.approved());
    assertEquals(
        List.of(PaymentRecord.Status.SUCCEEDED, PaymentRecord.Status.FAILED),
        service.payments(1).stream().map(PaymentRecord::status).toList());
  }

  @Test
  void insufficientFundsIsReportedAsDeclined() {
    var receipt = service.pay(1, 1, NO_FUNDS);
    assertFalse(receipt.approved());
    assertTrue(receipt.message().contains("insufficient"));
  }

  @Test
  void newAttemptClosesEarlierPendingAttempts() {
    repo.addPayment(PaymentRecord.Status.PENDING, 1);
    service.pay(1, 1, DECLINED);
    assertTrue(repo.payments.stream().noneMatch(p -> p.status() == PaymentRecord.Status.PENDING));
  }

  @Test
  void gatewayFailureIsADeclineNotACrash() {
    var broken =
        newService(
            (card, amount, currency, key) -> {
              throw new IllegalStateException("gateway down");
            });
    var receipt = broken.pay(1, 1, GOOD);
    assertFalse(receipt.approved());
    assertEquals(PaymentRecord.Status.FAILED, receipt.payment().status());
    assertEquals(Reservation.Status.PENDING_PAYMENT, receipt.reservation().status());
  }

  @Test
  void onlyTheOwningCustomerMayPay() {
    login(11, UserRole.CUSTOMER);
    assertForbidden(() -> service.pay(1, 1, GOOD));
    login(20, UserRole.FLIGHT_AGENT);
    assertForbidden(() -> service.pay(1, 1, GOOD));
    login(30, UserRole.SYSTEM_ADMINISTRATOR);
    assertForbidden(() -> service.pay(1, 1, GOOD));
    session.clear();
    assertThrows(RuntimeException.class, () -> service.pay(1, 1, GOOD));
    assertTrue(repo.payments.isEmpty());
    login(OWNER, UserRole.CUSTOMER);
    assertForbidden(() -> service.pay(99, 1, GOOD));
  }

  @Test
  void rejectsStaleCancelledPaidAndExpiredRequests() {
    assertCode(AccessFailure.Code.STALE_EDIT, () -> service.pay(1, 7, GOOD));

    repo.reservation = booking(Reservation.Status.CANCELLED, 2);
    assertCode(AccessFailure.Code.VALIDATION, () -> service.pay(1, 2, GOOD));

    repo.reservation = booking(Reservation.Status.CONFIRMED, 2);
    assertCode(AccessFailure.Code.VALIDATION, () -> service.pay(1, 2, GOOD));

    repo.reservation = booking(Reservation.Status.PENDING_PAYMENT, 1);
    var expired = new CardDetails("A", "4242424242424242", YearMonth.of(2026, 11), "123");
    assertCode(AccessFailure.Code.VALIDATION, () -> service.pay(1, 1, expired));
    assertTrue(repo.payments.isEmpty());
  }

  @Test
  void approvedPaymentForABookingChangedMeanwhileIsNotConfirmed() {
    var racing =
        newService(
            (card, amount, currency, key) -> {
              repo.reservation = booking(Reservation.Status.PENDING_PAYMENT, 2); // agent modified
              return PaymentGateway.Outcome.approve();
            });
    assertCode(AccessFailure.Code.STALE_EDIT, () -> racing.pay(1, 1, GOOD));
    assertEquals(Reservation.Status.PENDING_PAYMENT, repo.reservation.status());
    assertEquals(PaymentRecord.Status.FAILED, repo.payments.get(0).status());
    assertEquals(0, repo.confirmations);
  }

  @Test
  void paymentHistoryIsVisibleToOwnerAndAgentOnly() {
    service.pay(1, 1, DECLINED);
    assertEquals(1, service.payments(1).size());
    login(20, UserRole.FLIGHT_AGENT);
    assertEquals(1, service.payments(1).size());
    login(11, UserRole.CUSTOMER);
    assertForbidden(() -> service.payments(1));
    login(30, UserRole.SYSTEM_ADMINISTRATOR);
    assertForbidden(() -> service.payments(1));
  }

  private PaymentService newService(PaymentGateway gateway) {
    TransactionBoundary<PaymentRepository> transactions =
        new TransactionBoundary<>() {
          @Override
          public <T> T execute(TransactionWork<PaymentRepository, T> work) {
            return work.execute(repo);
          }
        };
    return new PaymentService(
        transactions,
        gateway,
        session,
        new AuthorizationPolicy(),
        Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private void login(long id, UserRole role) {
    session.clear();
    assertTrue(
        session.establishIfCurrent(
            session.beginLoginAttempt(), new AuthenticatedPrincipal(id, role)));
  }

  private static void assertForbidden(Runnable action) {
    assertCode(AccessFailure.Code.FORBIDDEN, action);
  }

  private static void assertCode(AccessFailure.Code code, Runnable action) {
    assertEquals(code, assertThrows(AccessFailure.class, action::run).code());
  }

  private static Reservation booking(Reservation.Status status, int revision) {
    return new Reservation(
        1,
        OWNER,
        "Avery Morgan",
        5,
        "FR-TEST",
        status,
        2,
        20000,
        "CAD",
        revision,
        "AC112",
        "YVR",
        "YYZ",
        Instant.parse("2026-12-15T15:00:00Z"),
        ZoneId.of("America/Vancouver"),
        Instant.parse("2026-11-01T00:00:00Z"));
  }

  /** In-memory stand-in that applies the same confirmation rules as the JPA adapter. */
  private static final class FakeRepository implements PaymentRepository {
    Reservation reservation;
    final List<PaymentRecord> payments = new ArrayList<>(); // oldest first
    int confirmations;
    private long nextId = 1;

    FakeRepository(Reservation reservation) {
      this.reservation = reservation;
    }

    void addPayment(PaymentRecord.Status status, int revision) {
      payments.add(
          new PaymentRecord(
              nextId++, 1, revision, 20000, "CAD", "SIMULATED_CARD", status, NOW, null));
    }

    @Override
    public Optional<Reservation> findReservation(long id) {
      return id == reservation.id() ? Optional.of(reservation) : Optional.empty();
    }

    @Override
    public List<PaymentRecord> payments(long id) {
      return payments.reversed();
    }

    @Override
    public PaymentRecord beginAttempt(
        long id,
        int revision,
        String key,
        long amount,
        String currency,
        String method,
        Instant now) {
      payments.replaceAll(
          p ->
              p.status() == PaymentRecord.Status.PENDING
                  ? replace(p, PaymentRecord.Status.FAILED, now)
                  : p);
      var attempt =
          new PaymentRecord(
              nextId++,
              id,
              revision,
              amount,
              currency,
              method,
              PaymentRecord.Status.PENDING,
              now,
              null);
      payments.add(attempt);
      return attempt;
    }

    @Override
    public Completion complete(long paymentId, boolean approved, long actorId, Instant now) {
      int index = indexOf(paymentId);
      var attempt = payments.get(index);
      boolean applies =
          approved
              && reservation.status() == Reservation.Status.PENDING_PAYMENT
              && reservation.revision() == attempt.pricedRevision();
      var done =
          replace(
              attempt, applies ? PaymentRecord.Status.SUCCEEDED : PaymentRecord.Status.FAILED, now);
      payments.set(index, done);
      if (applies) {
        confirmations++;
        var r = reservation;
        reservation =
            new Reservation(
                r.id(),
                r.ownerAccountId(),
                r.customerName(),
                r.flightId(),
                r.confirmationCode(),
                Reservation.Status.CONFIRMED,
                r.passengers(),
                r.totalMinor(),
                r.currency(),
                r.revision() + 1,
                r.flightNumber(),
                r.origin(),
                r.destination(),
                r.departure(),
                r.departureZone(),
                r.bookedAt());
      }
      return new Completion(done, reservation, applies);
    }

    private int indexOf(long id) {
      for (int i = 0; i < payments.size(); i++) {
        if (payments.get(i).id() == id) return i;
      }
      throw new IllegalStateException();
    }

    private static PaymentRecord replace(PaymentRecord p, PaymentRecord.Status status, Instant at) {
      return new PaymentRecord(
          p.id(),
          p.reservationId(),
          p.pricedRevision(),
          p.amountMinor(),
          p.currency(),
          p.method(),
          status,
          p.attemptedAt(),
          at);
    }
  }
}
