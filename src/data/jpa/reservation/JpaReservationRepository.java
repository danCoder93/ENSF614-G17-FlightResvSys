package data.jpa.reservation;

import business.domain.access.AccessFailure;
import business.domain.flight.FlightSummary;
import business.domain.reservation.Reservation;
import business.domain.reservation.ReservationRevision;
import business.interfaces.reservation.ReservationRepository;
import data.jpa.entity.CustomerProfileEntity;
import data.jpa.entity.FlightEntity;
import data.jpa.entity.ReservationAction;
import data.jpa.entity.ReservationEntity;
import data.jpa.entity.ReservationRevisionEntity;
import data.jpa.entity.ReservationRevisionId;
import data.jpa.entity.ReservationStatus;
import data.jpa.entity.UserAccountEntity;
import data.jpa.flight.JpaFlightQueryRepository;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Maps booking operations to the existing SQLite schema through transaction-scoped JPA. */
public final class JpaReservationRepository implements ReservationRepository {
  private final EntityManager em;

  public JpaReservationRepository(EntityManager em) {
    this.em = Objects.requireNonNull(em);
  }

  @Override
  public List<Reservation> findAll() {
    return em
        .createQuery(
            "SELECT r FROM ReservationEntity r ORDER BY r.bookedAtUtc DESC, r.reservationId DESC",
            ReservationEntity.class)
        .getResultList()
        .stream()
        .map(this::view)
        .toList();
  }

  @Override
  public List<Reservation> findByOwner(long accountId) {
    return em
        .createQuery(
            "SELECT r FROM ReservationEntity r WHERE r.customer.account.accountId = :accountId "
                + "ORDER BY r.bookedAtUtc DESC, r.reservationId DESC",
            ReservationEntity.class)
        .setParameter("accountId", accountId)
        .getResultList()
        .stream()
        .map(this::view)
        .toList();
  }

  @Override
  public Optional<Reservation> find(long id) {
    return Optional.ofNullable(em.find(ReservationEntity.class, id)).map(this::view);
  }

  @Override
  public List<ReservationRevision> history(long id) {
    return em
        .createQuery(
            "SELECT rev FROM ReservationRevisionEntity rev WHERE rev.id.reservationId = :id "
                + "ORDER BY rev.id.revisionNo",
            ReservationRevisionEntity.class)
        .setParameter("id", id)
        .getResultList()
        .stream()
        .map(JpaReservationRepository::revisionView)
        .toList();
  }

  @Override
  public List<FlightSummary> scheduledFlights() {
    // Reuse Package B's active-seat calculation; pending and confirmed hold seats, cancelled do
    // not.
    return new JpaFlightQueryRepository(em).findScheduledFlights();
  }

  @Override
  public Reservation create(
      long accountId,
      long flightId,
      int passengers,
      long totalMinor,
      String currency,
      String code,
      String requestKey,
      Instant now) {
    var customer =
        em
            .createQuery(
                "SELECT c FROM CustomerProfileEntity c WHERE c.account.accountId = :id",
                CustomerProfileEntity.class)
            .setParameter("id", accountId)
            .getResultList()
            .stream()
            .findFirst()
            .orElseThrow(
                () ->
                    new AccessFailure(
                        AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
                        null,
                        "Customer profile unavailable."));
    var booking =
        new ReservationEntity(
            customer,
            em.getReference(FlightEntity.class, flightId),
            code,
            requestKey,
            passengers,
            totalMinor,
            currency,
            now);
    em.persist(booking);
    em.flush(); // Generated reservation ID is required by the composite revision key.
    return snapshot(booking, accountId, ReservationAction.CREATED, now);
  }

  @Override
  public Reservation cancel(long id, long actorId, Instant now) {
    var booking = em.find(ReservationEntity.class, id);
    booking.recordStatus(ReservationStatus.CANCELLED, now);
    return snapshot(booking, actorId, ReservationAction.CANCELLED, now);
  }

  @Override
  public Reservation modify(
      long id,
      long actorId,
      long flightId,
      int passengers,
      long totalMinor,
      String currency,
      Instant now) {
    var booking = em.find(ReservationEntity.class, id);
    booking.modifyBooking(
        em.getReference(FlightEntity.class, flightId), passengers, totalMinor, currency);
    return snapshot(booking, actorId, ReservationAction.MODIFIED, now);
  }

  private Reservation snapshot(
      ReservationEntity booking, long actorId, ReservationAction action, Instant now) {
    var revision =
        ReservationRevisionEntity.snapshot(
            booking, em.getReference(UserAccountEntity.class, actorId), action, now);
    em.persist(revision);
    em.flush(); // Booking and its history are committed together by JpaTransactionBoundary.
    return view(booking, revision);
  }

  private Reservation view(ReservationEntity booking) {
    // Use the stored itinerary, not a mutable flight row, for historical reservations.
    var revision =
        em.find(
            ReservationRevisionEntity.class,
            new ReservationRevisionId(booking.getReservationId(), booking.getCurrentRevisionNo()));
    if (revision == null) {
      throw new IllegalStateException("Missing reservation revision");
    }
    return view(booking, revision);
  }

  private static Reservation view(ReservationEntity booking, ReservationRevisionEntity revision) {
    var customer = booking.getCustomer();
    return new Reservation(
        booking.getReservationId(),
        customer.getAccount().getAccountId(),
        customer.getFirstName() + " " + customer.getLastName(),
        booking.getFlight().getFlightId(),
        booking.getConfirmationCode(),
        Reservation.Status.valueOf(booking.getStatus().name()),
        booking.getPassengerCount(),
        booking.getTotalMinor(),
        booking.getCurrency(),
        booking.getCurrentRevisionNo(),
        revision.getFlightNumberSnapshot(),
        revision.getOriginAirportCodeSnapshot(),
        revision.getDestinationAirportCodeSnapshot(),
        revision.getDepartureAtUtcSnapshot(),
        ZoneId.of(revision.getOriginTimeZoneIdSnapshot()),
        booking.getBookedAtUtc());
  }

  private static ReservationRevision revisionView(ReservationRevisionEntity revision) {
    return new ReservationRevision(
        revision.getId().getRevisionNo(),
        revision.getAction().name(),
        Reservation.Status.valueOf(revision.getStatus().name()),
        revision.getFlightNumberSnapshot(),
        revision.getOriginAirportCodeSnapshot(),
        revision.getDestinationAirportCodeSnapshot(),
        revision.getDepartureAtUtcSnapshot(),
        ZoneId.of(revision.getOriginTimeZoneIdSnapshot()),
        revision.getPassengerCount(),
        revision.getTotalMinor(),
        revision.getCurrency(),
        revision.getChangedAtUtc());
  }
}
