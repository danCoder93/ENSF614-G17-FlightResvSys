package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/** Append-only snapshot of a reservation after one committed operation. */
@Entity
@Table(name = "reservation_revision")
public class ReservationRevisionEntity {
  @EmbeddedId private ReservationRevisionId id;

  @MapsId("reservationId")
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "reservation_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_revision_reservation"))
  private ReservationEntity reservation;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "flight_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_revision_flight"))
  private FlightEntity flight;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "changed_by_account_id", foreignKey = @ForeignKey(name = "fk_revision_actor"))
  private UserAccountEntity changedBy;

  @Enumerated(EnumType.STRING)
  @Column(name = "action", nullable = false, length = 16, columnDefinition = "TEXT")
  private ReservationAction action;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 20, columnDefinition = "TEXT")
  private ReservationStatus status;

  @Column(name = "passenger_count", nullable = false, columnDefinition = "INTEGER")
  private Integer passengerCount;

  @Column(name = "total_minor", nullable = false, columnDefinition = "INTEGER")
  private Long totalMinor;

  @Column(name = "currency", nullable = false, length = 3, columnDefinition = "TEXT")
  private String currency;

  @Column(name = "airline_code_snapshot", nullable = false, length = 3, columnDefinition = "TEXT")
  private String airlineCodeSnapshot;

  @Column(name = "flight_number_snapshot", nullable = false, length = 16, columnDefinition = "TEXT")
  private String flightNumberSnapshot;

  @Column(
      name = "origin_airport_code_snapshot",
      nullable = false,
      length = 3,
      columnDefinition = "TEXT")
  private String originAirportCodeSnapshot;

  @Column(
      name = "destination_airport_code_snapshot",
      nullable = false,
      length = 3,
      columnDefinition = "TEXT")
  private String destinationAirportCodeSnapshot;

  @Column(
      name = "origin_time_zone_id_snapshot",
      nullable = false,
      length = 100,
      columnDefinition = "TEXT")
  private String originTimeZoneIdSnapshot;

  @Column(
      name = "destination_time_zone_id_snapshot",
      nullable = false,
      length = 100,
      columnDefinition = "TEXT")
  private String destinationTimeZoneIdSnapshot;

  @Column(
      name = "departure_at_utc_snapshot",
      nullable = false,
      length = 24,
      columnDefinition = "TEXT")
  private Instant departureAtUtcSnapshot;

  @Column(
      name = "arrival_at_utc_snapshot",
      nullable = false,
      length = 24,
      columnDefinition = "TEXT")
  private Instant arrivalAtUtcSnapshot;

  @Column(name = "changed_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant changedAtUtc;

  protected ReservationRevisionEntity() {}

  public static ReservationRevisionEntity snapshot(
      ReservationEntity reservation,
      UserAccountEntity changedBy,
      ReservationAction action,
      Instant changedAtUtc) {
    Objects.requireNonNull(reservation, "reservation");
    FlightEntity flight = reservation.getFlight();
    RouteEntity route = flight.getRoute();

    ReservationRevisionEntity revision = new ReservationRevisionEntity();
    revision.id =
        new ReservationRevisionId(
            reservation.getReservationId(), reservation.getCurrentRevisionNo());
    revision.reservation = reservation;
    revision.flight = flight;
    revision.changedBy = changedBy;
    revision.action = Objects.requireNonNull(action, "action");
    revision.status = reservation.getStatus();
    revision.passengerCount = reservation.getPassengerCount();
    revision.totalMinor = reservation.getTotalMinor();
    revision.currency = reservation.getCurrency();
    revision.airlineCodeSnapshot = flight.getAirline().getAirlineCode();
    revision.flightNumberSnapshot = flight.getFlightNumber();
    revision.originAirportCodeSnapshot = route.getOriginAirport().getAirportCode();
    revision.destinationAirportCodeSnapshot = route.getDestinationAirport().getAirportCode();
    revision.originTimeZoneIdSnapshot = route.getOriginAirport().getTimeZoneId();
    revision.destinationTimeZoneIdSnapshot = route.getDestinationAirport().getTimeZoneId();
    revision.departureAtUtcSnapshot = flight.getDepartureAtUtc();
    revision.arrivalAtUtcSnapshot = flight.getArrivalAtUtc();
    revision.changedAtUtc = Objects.requireNonNull(changedAtUtc, "changedAtUtc");
    return revision;
  }

  public ReservationRevisionId getId() {
    return id;
  }

  public ReservationEntity getReservation() {
    return reservation;
  }

  public FlightEntity getFlight() {
    return flight;
  }

  public UserAccountEntity getChangedBy() {
    return changedBy;
  }

  public ReservationAction getAction() {
    return action;
  }

  public ReservationStatus getStatus() {
    return status;
  }

  public Integer getPassengerCount() {
    return passengerCount;
  }

  public Long getTotalMinor() {
    return totalMinor;
  }

  public String getCurrency() {
    return currency;
  }

  public String getAirlineCodeSnapshot() {
    return airlineCodeSnapshot;
  }

  public String getFlightNumberSnapshot() {
    return flightNumberSnapshot;
  }

  public String getOriginAirportCodeSnapshot() {
    return originAirportCodeSnapshot;
  }

  public String getDestinationAirportCodeSnapshot() {
    return destinationAirportCodeSnapshot;
  }

  public String getOriginTimeZoneIdSnapshot() {
    return originTimeZoneIdSnapshot;
  }

  public String getDestinationTimeZoneIdSnapshot() {
    return destinationTimeZoneIdSnapshot;
  }

  public Instant getDepartureAtUtcSnapshot() {
    return departureAtUtcSnapshot;
  }

  public Instant getArrivalAtUtcSnapshot() {
    return arrivalAtUtcSnapshot;
  }

  public Instant getChangedAtUtc() {
    return changedAtUtc;
  }
}
