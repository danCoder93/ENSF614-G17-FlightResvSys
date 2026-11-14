package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinColumns;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/** One simulated payment attempt; attempts remain separate historical records. */
@Entity
@Table(name = "payment_record")
public class PaymentRecordEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "payment_id", nullable = false, columnDefinition = "INTEGER")
  private Long paymentId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumns(
      value = {
        @JoinColumn(
            name = "reservation_id",
            referencedColumnName = "reservation_id",
            nullable = false),
        @JoinColumn(
            name = "priced_revision_no",
            referencedColumnName = "revision_no",
            nullable = false)
      },
      foreignKey = @ForeignKey(name = "fk_payment_priced_revision"))
  private ReservationRevisionEntity pricedRevision;

  @Column(name = "attempt_key", nullable = false, length = 64, columnDefinition = "TEXT")
  private String attemptKey;

  @Column(name = "amount_minor", nullable = false, columnDefinition = "INTEGER")
  private Long amountMinor;

  @Column(name = "currency", nullable = false, length = 3, columnDefinition = "TEXT")
  private String currency;

  @Column(name = "method", nullable = false, length = 32, columnDefinition = "TEXT")
  private String method;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 16, columnDefinition = "TEXT")
  private PaymentStatus status = PaymentStatus.PENDING;

  @Column(name = "attempted_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant attemptedAtUtc;

  @Column(name = "completed_at_utc", length = 24, columnDefinition = "TEXT")
  private Instant completedAtUtc;

  protected PaymentRecordEntity() {}

  public PaymentRecordEntity(
      ReservationRevisionEntity pricedRevision,
      String attemptKey,
      Long amountMinor,
      String currency,
      String method,
      Instant attemptedAtUtc) {
    this.pricedRevision = Objects.requireNonNull(pricedRevision, "pricedRevision");
    this.attemptKey = Objects.requireNonNull(attemptKey, "attemptKey");
    this.amountMinor = Objects.requireNonNull(amountMinor, "amountMinor");
    this.currency = Objects.requireNonNull(currency, "currency");
    this.method = Objects.requireNonNull(method, "method");
    this.attemptedAtUtc = Objects.requireNonNull(attemptedAtUtc, "attemptedAtUtc");
  }

  public Long getPaymentId() {
    return paymentId;
  }

  public ReservationRevisionEntity getPricedRevision() {
    return pricedRevision;
  }

  public String getAttemptKey() {
    return attemptKey;
  }

  public Long getAmountMinor() {
    return amountMinor;
  }

  public String getCurrency() {
    return currency;
  }

  public String getMethod() {
    return method;
  }

  public PaymentStatus getStatus() {
    return status;
  }

  public Instant getAttemptedAtUtc() {
    return attemptedAtUtc;
  }

  public Instant getCompletedAtUtc() {
    return completedAtUtc;
  }

  public void complete(PaymentStatus status, Instant completedAtUtc) {
    PaymentStatus nextStatus = Objects.requireNonNull(status, "status");
    if (nextStatus == PaymentStatus.PENDING) {
      throw new IllegalArgumentException("A completed payment attempt needs a terminal status");
    }
    Instant nextCompletedAtUtc = Objects.requireNonNull(completedAtUtc, "completedAtUtc");
    if (this.status != PaymentStatus.PENDING) {
      throw new IllegalStateException("A terminal payment attempt cannot be changed");
    }
    this.status = nextStatus;
    this.completedAtUtc = nextCompletedAtUtc;
  }
}
