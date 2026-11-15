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

/** Concrete, dated flight occurrence offered for booking. */
@Entity
@Table(
    name = "flight",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_flight_carrier_number_departure",
            columnNames = {"airline_id", "flight_number", "departure_at_utc"}))
public class FlightEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "flight_id", nullable = false, columnDefinition = "INTEGER")
  private Long flightId;

  @Column(name = "flight_number", nullable = false, length = 16, columnDefinition = "TEXT")
  private String flightNumber;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "airline_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_flight_airline"))
  private AirlineEntity airline;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "route_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_flight_route"))
  private RouteEntity route;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "aircraft_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_flight_aircraft"))
  private AircraftEntity aircraft;

  @Column(name = "seat_capacity", nullable = false, columnDefinition = "INTEGER")
  private Integer seatCapacity;

  @Column(name = "departure_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant departureAtUtc;

  @Column(name = "arrival_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant arrivalAtUtc;

  @Column(name = "fare_minor", nullable = false, columnDefinition = "INTEGER")
  private Long fareMinor;

  @Column(name = "fare_currency", nullable = false, length = 3, columnDefinition = "TEXT")
  private String fareCurrency;

  @Enumerated(EnumType.STRING)
  @Column(name = "flight_status", nullable = false, length = 16, columnDefinition = "TEXT")
  private FlightStatus flightStatus = FlightStatus.SCHEDULED;

  protected FlightEntity() {}

  public FlightEntity(
      String flightNumber,
      AirlineEntity airline,
      RouteEntity route,
      AircraftEntity aircraft,
      Integer seatCapacity,
      Instant departureAtUtc,
      Instant arrivalAtUtc,
      Long fareMinor,
      String fareCurrency) {
    this.flightNumber = normalizeFlightNumber(flightNumber);
    this.airline = Objects.requireNonNull(airline, "airline");
    this.route = Objects.requireNonNull(route, "route");
    this.aircraft = Objects.requireNonNull(aircraft, "aircraft");
    this.seatCapacity = Objects.requireNonNull(seatCapacity, "seatCapacity");
    this.departureAtUtc = Objects.requireNonNull(departureAtUtc, "departureAtUtc");
    this.arrivalAtUtc = Objects.requireNonNull(arrivalAtUtc, "arrivalAtUtc");
    this.fareMinor = Objects.requireNonNull(fareMinor, "fareMinor");
    this.fareCurrency = Objects.requireNonNull(fareCurrency, "fareCurrency");
  }

  public Long getFlightId() {
    return flightId;
  }

  public String getFlightNumber() {
    return flightNumber;
  }

  public AirlineEntity getAirline() {
    return airline;
  }

  public void setAirline(AirlineEntity airline) {
    this.airline = Objects.requireNonNull(airline, "airline");
  }

  public RouteEntity getRoute() {
    return route;
  }

  public void setRoute(RouteEntity route) {
    this.route = Objects.requireNonNull(route, "route");
  }

  public AircraftEntity getAircraft() {
    return aircraft;
  }

  public void setAircraft(AircraftEntity aircraft) {
    this.aircraft = Objects.requireNonNull(aircraft, "aircraft");
  }

  public Integer getSeatCapacity() {
    return seatCapacity;
  }

  public void setSeatCapacity(Integer seatCapacity) {
    this.seatCapacity = Objects.requireNonNull(seatCapacity, "seatCapacity");
  }

  public void setFlightNumber(String flightNumber) {
    this.flightNumber = normalizeFlightNumber(flightNumber);
  }

  public Instant getDepartureAtUtc() {
    return departureAtUtc;
  }

  /**
   * Changes the current schedule only. The feature transaction must also append an itinerary
   * revision for every affected active reservation using its reservation mapping.
   */
  public void reschedule(Instant departureAtUtc, Instant arrivalAtUtc) {
    Instant nextDepartureAtUtc = Objects.requireNonNull(departureAtUtc, "departureAtUtc");
    Instant nextArrivalAtUtc = Objects.requireNonNull(arrivalAtUtc, "arrivalAtUtc");
    this.departureAtUtc = nextDepartureAtUtc;
    this.arrivalAtUtc = nextArrivalAtUtc;
  }

  public Instant getArrivalAtUtc() {
    return arrivalAtUtc;
  }

  public Long getFareMinor() {
    return fareMinor;
  }

  public void setFare(Long fareMinor, String currency) {
    Long nextFareMinor = Objects.requireNonNull(fareMinor, "fareMinor");
    String nextFareCurrency = Objects.requireNonNull(currency, "currency");
    this.fareMinor = nextFareMinor;
    this.fareCurrency = nextFareCurrency;
  }

  public String getFareCurrency() {
    return fareCurrency;
  }

  public FlightStatus getFlightStatus() {
    return flightStatus;
  }

  public void setFlightStatus(FlightStatus flightStatus) {
    this.flightStatus = Objects.requireNonNull(flightStatus, "flightStatus");
  }

  private static String normalizeFlightNumber(String flightNumber) {
    String normalized =
        Objects.requireNonNull(flightNumber, "flightNumber")
            .trim()
            .toUpperCase(java.util.Locale.ROOT);
    if (normalized.isEmpty() || normalized.length() > 16) {
      throw new IllegalArgumentException("Flight number must contain between 1 and 16 characters");
    }
    for (int index = 0; index < normalized.length(); index++) {
      char character = normalized.charAt(index);
      if (!((character >= 'A' && character <= 'Z') || (character >= '0' && character <= '9'))) {
        throw new IllegalArgumentException(
            "Flight number may contain only ASCII letters and digits");
      }
    }
    return normalized;
  }
}
