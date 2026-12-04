package business.domain.payment;

import java.time.Instant;

/** One simulated payment attempt, tied to the reservation revision whose price it paid. */
public record PaymentRecord(
    long id,
    long reservationId,
    int pricedRevision,
    long amountMinor,
    String currency,
    String method,
    Status status,
    Instant attemptedAt,
    Instant completedAt) {
  public enum Status {
    PENDING,
    SUCCEEDED,
    FAILED
  }
}
