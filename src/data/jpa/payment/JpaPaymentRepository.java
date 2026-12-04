package data.jpa.payment;

import business.domain.access.AccessFailure;
import business.domain.payment.PaymentRecord;
import business.domain.reservation.Reservation;
import business.interfaces.payment.PaymentRepository;
import data.jpa.entity.FlightStatus;
import data.jpa.entity.PaymentRecordEntity;
import data.jpa.entity.PaymentStatus;
import data.jpa.entity.ReservationAction;
import data.jpa.entity.ReservationEntity;
import data.jpa.entity.ReservationRevisionEntity;
import data.jpa.entity.ReservationRevisionId;
import data.jpa.entity.ReservationStatus;
import data.jpa.entity.UserAccountEntity;
import data.jpa.reservation.JpaReservationRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Maps payment attempts and booking confirmation to the existing schema in one JPA transaction. */
public final class JpaPaymentRepository implements PaymentRepository {
  private final EntityManager em;
  private final JpaReservationRepository reservations;

  public JpaPaymentRepository(EntityManager em) {
    this.em = Objects.requireNonNull(em);
    this.reservations = new JpaReservationRepository(em);
  }

  @Override
  public Optional<Reservation> findReservation(long reservationId) {
    return reservations.find(reservationId);
  }

  @Override
  public List<PaymentRecord> payments(long reservationId) {
    return em
        .createQuery(
            "SELECT p FROM PaymentRecordEntity p WHERE p.pricedRevision.id.reservationId = :id "
                + "ORDER BY p.attemptedAtUtc DESC, p.paymentId DESC",
            PaymentRecordEntity.class)
        .setParameter("id", reservationId)
        .getResultList()
        .stream()
        .map(JpaPaymentRepository::view)
        .toList();
  }

  @Override
  public PaymentRecord beginAttempt(
      long reservationId,
      int pricedRevision,
      String attemptKey,
      long amountMinor,
      String currency,
      String method,
      Instant now) {
    var revision =
        em.find(
            ReservationRevisionEntity.class,
            new ReservationRevisionId(reservationId, pricedRevision));
    if (revision == null) {
      throw new IllegalStateException("Missing reservation revision");
    }
    if (revision.getReservation().getFlight().getFlightStatus() != FlightStatus.SCHEDULED) {
      throw new AccessFailure(
          AccessFailure.Code.VALIDATION, null, "Only bookings for scheduled flights can be paid.");
    }
    var open =
        em.createQuery(
                "SELECT p FROM PaymentRecordEntity p WHERE p.pricedRevision.id.reservationId = :id "
                    + "AND p.status = :status",
                PaymentRecordEntity.class)
            .setParameter("id", reservationId)
            .setParameter("status", PaymentStatus.PENDING)
            .getResultList();
    for (var earlier : open) {
      earlier.complete(PaymentStatus.FAILED, latest(now, earlier.getAttemptedAtUtc()));
    }
    var attempt = new PaymentRecordEntity(revision, attemptKey, amountMinor, currency, method, now);
    em.persist(attempt);
    em.flush();
    return view(attempt);
  }

  @Override
  public Completion complete(long paymentId, boolean approved, long actorId, Instant now) {
    var payment = em.find(PaymentRecordEntity.class, paymentId);
    if (payment == null || payment.getStatus() != PaymentStatus.PENDING) {
      throw new AccessFailure(
          AccessFailure.Code.STALE_EDIT, null, "The payment attempt is no longer pending.");
    }
    var priced = payment.getPricedRevision();
    ReservationEntity booking = em.find(ReservationEntity.class, priced.getId().getReservationId());
    Instant completedAt = latest(now, payment.getAttemptedAtUtc());
    boolean applies =
        approved
            && booking.getStatus() == ReservationStatus.PENDING_PAYMENT
            && booking.getFlight().getFlightStatus() == FlightStatus.SCHEDULED
            && booking.getCurrentRevisionNo().equals(priced.getId().getRevisionNo());
    if (applies) {
      payment.complete(PaymentStatus.SUCCEEDED, completedAt);
      booking.recordStatus(ReservationStatus.CONFIRMED, null);
      em.persist(
          ReservationRevisionEntity.snapshot(
              booking,
              em.getReference(UserAccountEntity.class, actorId),
              ReservationAction.CONFIRMED,
              completedAt));
    } else {
      payment.complete(PaymentStatus.FAILED, completedAt);
    }
    em.flush(); // Payment, booking status and history revision commit together.
    var current =
        reservations.find(booking.getReservationId()).orElseThrow(IllegalStateException::new);
    return new Completion(view(payment), current, applies);
  }

  private static Instant latest(Instant first, Instant second) {
    return first.isBefore(second) ? second : first;
  }

  private static PaymentRecord view(PaymentRecordEntity payment) {
    var id = payment.getPricedRevision().getId();
    return new PaymentRecord(
        payment.getPaymentId(),
        id.getReservationId(),
        id.getRevisionNo(),
        payment.getAmountMinor(),
        payment.getCurrency(),
        payment.getMethod(),
        PaymentRecord.Status.valueOf(payment.getStatus().name()),
        payment.getAttemptedAtUtc(),
        payment.getCompletedAtUtc());
  }
}
