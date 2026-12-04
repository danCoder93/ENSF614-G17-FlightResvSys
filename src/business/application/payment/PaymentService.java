package business.application.payment;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.access.Permission;
import business.domain.account.UserRole;
import business.domain.payment.CardDetails;
import business.domain.payment.PaymentReceipt;
import business.domain.payment.PaymentRecord;
import business.domain.reservation.Reservation;
import business.interfaces.access.CurrentSession;
import business.interfaces.payment.PaymentGateway;
import business.interfaces.payment.PaymentRepository;
import business.interfaces.persistence.TransactionBoundary;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Payment controller: checks role, ownership and booking state, records the attempt, asks the
 * gateway, then confirms the booking. The attempt is saved before the gateway is called and
 * completed in a second transaction, so a crash leaves a pending attempt and never a confirmed
 * booking without a payment record.
 */
public final class PaymentService {
  /** Value stored in payment_record.method for every simulated card payment. */
  public static final String METHOD = "SIMULATED_CARD";

  private final TransactionBoundary<PaymentRepository> transactions;
  private final PaymentGateway gateway;
  private final CurrentSession session;
  private final AuthorizationPolicy authorization;
  private final Clock clock;

  public PaymentService(
      TransactionBoundary<PaymentRepository> transactions,
      PaymentGateway gateway,
      CurrentSession session,
      AuthorizationPolicy authorization,
      Clock clock) {
    this.transactions = Objects.requireNonNull(transactions);
    this.gateway = Objects.requireNonNull(gateway);
    this.session = Objects.requireNonNull(session);
    this.authorization = Objects.requireNonNull(authorization);
    this.clock = Objects.requireNonNull(clock);
  }

  /**
   * Pays the booking's current total. A declined card is a normal result (the receipt is not
   * approved and the booking stays pending); only invalid, stale or forbidden requests throw.
   */
  public PaymentReceipt pay(long reservationId, int expectedRevision, CardDetails card) {
    Objects.requireNonNull(card, "card");
    var principal = requireCustomer();
    Instant now = clock.instant();
    if (card.isExpiredAt(YearMonth.from(now.atZone(ZoneOffset.UTC)))) {
      throw invalid("expiry", "The card has expired.");
    }
    String attemptKey =
        "PAY-"
            + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 24)
                .toUpperCase(Locale.ROOT);
    PaymentRecord attempt =
        transactions.execute(
            repo -> {
              var booking =
                  repo.findReservation(reservationId).orElseThrow(PaymentService::forbidden);
              authorization.requireOwnerAndPermission(
                  principal, booking.ownerAccountId(), Permission.PAY_OWN_RESERVATION);
              checkPayable(booking, expectedRevision, now);
              return repo.beginAttempt(
                  booking.id(),
                  booking.revision(),
                  attemptKey,
                  booking.totalMinor(),
                  booking.currency(),
                  METHOD,
                  now);
            });

    PaymentGateway.Outcome outcome;
    try {
      outcome = gateway.authorize(card, attempt.amountMinor(), attempt.currency(), attemptKey);
    } catch (RuntimeException failure) {
      outcome = PaymentGateway.Outcome.decline("The payment service is unavailable. Try again.");
    }
    boolean approved = outcome.approved();
    Instant finished = clock.instant();
    Instant completedAt = finished.isBefore(now) ? now : finished;
    var completion =
        transactions.execute(
            repo -> repo.complete(attempt.id(), approved, principal.accountId(), completedAt));
    if (approved && !completion.confirmed()) {
      // The failed attempt is already committed; the booking or flight changed during payment.
      throw new AccessFailure(
          AccessFailure.Code.STALE_EDIT,
          null,
          "The booking or flight changed while paying; no charge was kept.");
    }
    return new PaymentReceipt(
        completion.payment(),
        completion.reservation(),
        approved ? "Payment approved. Your booking is confirmed." : outcome.message());
  }

  /** Payment attempts for a booking: the owner's own, or any booking for a flight agent. */
  public List<PaymentRecord> payments(long reservationId) {
    var principal = session.requirePrincipal();
    return transactions.execute(
        repo -> {
          var booking = repo.findReservation(reservationId).orElseThrow(PaymentService::forbidden);
          switch (principal.role()) {
            case CUSTOMER ->
                authorization.requireOwnerAndPermission(
                    principal, booking.ownerAccountId(), Permission.VIEW_OWN_RESERVATIONS);
            case FLIGHT_AGENT ->
                authorization.require(principal, Permission.VIEW_CUSTOMER_RESERVATIONS);
            default -> throw forbidden();
          }
          return repo.payments(reservationId);
        });
  }

  private AuthenticatedPrincipal requireCustomer() {
    var principal = session.requirePrincipal();
    // Booking operations are customer-only even though the shared policy lists the permission
    // for staff roles too.
    if (principal.role() != UserRole.CUSTOMER) {
      throw forbidden();
    }
    authorization.require(principal, Permission.PAY_OWN_RESERVATION);
    return principal;
  }

  private static void checkPayable(Reservation booking, int expectedRevision, Instant now) {
    if (booking.revision() != expectedRevision) {
      throw new AccessFailure(AccessFailure.Code.STALE_EDIT, null, "Booking changed.");
    }
    switch (booking.status()) {
      case CANCELLED -> throw invalid(null, "Cancelled reservations cannot be paid.");
      case CONFIRMED -> throw invalid(null, "This booking is already paid.");
      case PENDING_PAYMENT -> {}
    }
    if (!booking.departure().isAfter(now)) {
      throw invalid(null, "Departed reservations cannot be paid.");
    }
  }

  private static AccessFailure invalid(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }

  private static AccessFailure forbidden() {
    return new AccessFailure(AccessFailure.Code.FORBIDDEN, null, "You are not allowed to do that.");
  }
}
