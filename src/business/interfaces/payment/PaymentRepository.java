package business.interfaces.payment;

import business.domain.payment.PaymentRecord;
import business.domain.reservation.Reservation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Feature port: all calls in one use case share the same transaction. */
public interface PaymentRepository {
  Optional<Reservation> findReservation(long reservationId);

  List<PaymentRecord> payments(long reservationId);

  /**
   * Records a pending attempt priced at the reservation's current revision if its flight is still
   * scheduled. Earlier pending attempts for the reservation are closed as failed because only one
   * attempt can be in flight.
   */
  PaymentRecord beginAttempt(
      long reservationId,
      int pricedRevision,
      String attemptKey,
      long amountMinor,
      String currency,
      String method,
      Instant now);

  /**
   * Finishes a pending attempt. An approved attempt confirms the reservation and appends a history
   * revision in the same transaction, but only if the flight is still scheduled and the reservation
   * is still pending payment at the revision that was priced; otherwise the attempt is recorded as
   * failed and nothing is confirmed.
   */
  Completion complete(long paymentId, boolean approved, long actorId, Instant now);

  /** {@code confirmed} is false when an approved attempt could not be applied. */
  record Completion(PaymentRecord payment, Reservation reservation, boolean confirmed) {}
}
