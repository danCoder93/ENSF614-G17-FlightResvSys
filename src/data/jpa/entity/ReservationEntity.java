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
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;

/** Current state of a booking; change snapshots are held by ReservationRevisionEntity. */
@Entity
@Table(
    name = "reservation",
    uniqueConstraints = {
      @UniqueConstraint(
          name = "uq_reservation_confirmation_code",
          columnNames = "confirmation_code"),
      @UniqueConstraint(
          name = "uq_reservation_booking_request",
          columnNames = "booking_request_key")
    })
public class ReservationEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "reservation_id", nullable = false, columnDefinition = "INTEGER")
  private Long reservationId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "customer_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_reservation_customer"))
  private CustomerProfileEntity customer;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "flight_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_reservation_flight"))
  private FlightEntity flight;

  @Column(name = "confirmation_code", nullable = false, length = 64, columnDefinition = "TEXT")
  private String confirmationCode;

  @Column(name = "booking_request_key", nullable = false, length = 64, columnDefinition = "TEXT")
  private String bookingRequestKey;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 20, columnDefinition = "TEXT")
  private ReservationStatus status = ReservationStatus.PENDING_PAYMENT;

  @Column(name = "passenger_count", nullable = false, columnDefinition = "INTEGER")
  private Integer passengerCount;

  @Column(name = "total_minor", nullable = false, columnDefinition = "INTEGER")
  private Long totalMinor;

  @Column(name = "currency", nullable = false, length = 3, columnDefinition = "TEXT")
  private String currency;

  @Column(name = "booked_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant bookedAtUtc;

  @Column(name = "cancelled_at_utc", length = 24, columnDefinition = "TEXT")
  private Instant cancelledAtUtc;

  @Column(name = "current_revision_no", nullable = false, columnDefinition = "INTEGER DEFAULT 1")
  private Integer currentRevisionNo = 1;

  protected ReservationEntity() {}

  public ReservationEntity(
      CustomerProfileEntity customer,
      FlightEntity flight,
      String confirmationCode,
      String bookingRequestKey,
      Integer passengerCount,
      Long totalMinor,
      String currency,
      Instant bookedAtUtc) {
    this.customer = Objects.requireNonNull(customer, "customer");
    this.flight = Objects.requireNonNull(flight, "flight");
    this.confirmationCode = Objects.requireNonNull(confirmationCode, "confirmationCode");
    this.bookingRequestKey = Objects.requireNonNull(bookingRequestKey, "bookingRequestKey");
    this.passengerCount = requirePositive(passengerCount, "passengerCount");
    this.totalMinor = requireNonNegative(totalMinor, "totalMinor");
    this.currency = Objects.requireNonNull(currency, "currency");
    this.bookedAtUtc = Objects.requireNonNull(bookedAtUtc, "bookedAtUtc");
  }

  public Long getReservationId() {
    return reservationId;
  }

  public CustomerProfileEntity getCustomer() {
    return customer;
  }

  public FlightEntity getFlight() {
    return flight;
  }

  public String getConfirmationCode() {
    return confirmationCode;
  }

  public String getBookingRequestKey() {
    return bookingRequestKey;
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

  public Instant getBookedAtUtc() {
    return bookedAtUtc;
  }

  public Instant getCancelledAtUtc() {
    return cancelledAtUtc;
  }

  public Integer getCurrentRevisionNo() {
    return currentRevisionNo;
  }

  public void changeFlight(FlightEntity flight) {
    FlightEntity nextFlight = Objects.requireNonNull(flight, "flight");
    if (!isSameFlight(this.flight, nextFlight)) {
      Integer nextRevision = nextRevisionNo();
      this.flight = nextFlight;
      currentRevisionNo = nextRevision;
    }
  }

  /**
   * Advances the booking history sequence after its referenced flight's itinerary is rescheduled.
   * The feature transaction must call this for each affected active reservation and persist a
   * matching revision snapshot in the same transaction as the flight update.
   */
  public void recordFlightItineraryChange() {
    advanceRevision();
  }

  public void recordStatus(ReservationStatus status, Instant cancelledAtUtc) {
    ReservationStatus nextStatus = Objects.requireNonNull(status, "status");
    if ((nextStatus == ReservationStatus.CANCELLED) != (cancelledAtUtc != null)) {
      throw new IllegalArgumentException("Cancellation state and timestamp must agree");
    }
    if (cancelledAtUtc != null && cancelledAtUtc.isBefore(bookedAtUtc)) {
      throw new IllegalArgumentException("Cancellation time cannot precede booking time");
    }
    Integer nextRevision = nextRevisionNo();
    this.status = nextStatus;
    this.cancelledAtUtc = cancelledAtUtc;
    currentRevisionNo = nextRevision;
  }

  public void modify(Integer passengerCount, Long totalMinor, String currency) {
    Integer nextPassengerCount = requirePositive(passengerCount, "passengerCount");
    Long nextTotalMinor = requireNonNegative(totalMinor, "totalMinor");
    String nextCurrency = Objects.requireNonNull(currency, "currency");
    Integer nextRevision = nextRevisionNo();
    this.passengerCount = nextPassengerCount;
    this.totalMinor = nextTotalMinor;
    this.currency = nextCurrency;
    currentRevisionNo = nextRevision;
  }

  /** Changes the itinerary and price together, producing exactly one history revision. */
  public void modifyBooking(
      FlightEntity flight, Integer passengerCount, Long totalMinor, String currency) {
    FlightEntity nextFlight = Objects.requireNonNull(flight, "flight");
    Integer nextPassengerCount = requirePositive(passengerCount, "passengerCount");
    Long nextTotalMinor = requireNonNegative(totalMinor, "totalMinor");
    String nextCurrency = Objects.requireNonNull(currency, "currency");
    Integer nextRevision = nextRevisionNo();
    this.flight = nextFlight;
    this.passengerCount = nextPassengerCount;
    this.totalMinor = nextTotalMinor;
    this.currency = nextCurrency;
    this.currentRevisionNo = nextRevision;
  }

  private void advanceRevision() {
    currentRevisionNo = nextRevisionNo();
  }

  private Integer nextRevisionNo() {
    return Math.addExact(currentRevisionNo, 1);
  }

  private static boolean isSameFlight(FlightEntity left, FlightEntity right) {
    if (left == right) {
      return true;
    }
    Long leftId = left.getFlightId();
    Long rightId = right.getFlightId();
    return leftId != null && leftId.equals(rightId);
  }

  private static Integer requirePositive(Integer value, String name) {
    Objects.requireNonNull(value, name);
    if (value <= 0) {
      throw new IllegalArgumentException(name + " must be positive");
    }
    return value;
  }

  private static Long requireNonNegative(Long value, String name) {
    Objects.requireNonNull(value, name);
    if (value < 0) {
      throw new IllegalArgumentException(name + " must not be negative");
    }
    return value;
  }
}
