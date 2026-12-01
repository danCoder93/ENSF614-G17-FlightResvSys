package data.jpa.flight;

import business.domain.flight.FlightSummary;
import business.interfaces.flight.FlightQueryRepository;
import data.jpa.entity.AirlineEntity;
import data.jpa.entity.AirportEntity;
import data.jpa.entity.FlightEntity;
import data.jpa.entity.FlightStatus;
import data.jpa.entity.ReservationStatus;
import data.jpa.entity.RouteEntity;
import jakarta.persistence.EntityManager;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// Adapters Pattern - Adapter
/** JPA adapter querying scheduled flights and computing available seat counts. */
public final class JpaFlightQueryRepository implements FlightQueryRepository {
  private final EntityManager entityManager;

  public JpaFlightQueryRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public List<FlightSummary> findScheduledFlights() {
    List<FlightEntity> flights =
        entityManager
            .createQuery(
                "SELECT f FROM FlightEntity f "
                    + "JOIN FETCH f.airline "
                    + "JOIN FETCH f.route r "
                    + "JOIN FETCH r.originAirport "
                    + "JOIN FETCH r.destinationAirport "
                    + "WHERE f.flightStatus = :status "
                    + "ORDER BY f.departureAtUtc ASC, f.flightNumber ASC, f.flightId ASC",
                FlightEntity.class)
            .setParameter("status", FlightStatus.SCHEDULED)
            .getResultList();
    if (flights.isEmpty()) {
      return List.of();
    }
    Map<Long, Long> reservedSeatsByFlight = findReservedSeatCounts();
    return flights.stream()
        .map(
            entity ->
                toSummary(entity, reservedSeatsByFlight.getOrDefault(entity.getFlightId(), 0L)))
        .toList();
  }

  private Map<Long, Long> findReservedSeatCounts() {
    List<Object[]> rows =
        entityManager
            .createQuery(
                "SELECT r.flight.flightId, SUM(r.passengerCount) "
                    + "FROM ReservationEntity r "
                    + "WHERE r.flight.flightStatus = :status AND r.status <> :cancelled "
                    + "GROUP BY r.flight.flightId",
                Object[].class)
            .setParameter("status", FlightStatus.SCHEDULED)
            .setParameter("cancelled", ReservationStatus.CANCELLED)
            .getResultList();
    Map<Long, Long> counts = new HashMap<>(rows.size());
    for (Object[] row : rows) {
      Long flightId = (Long) row[0];
      Number sum = (Number) row[1];
      if (flightId != null && sum != null) {
        counts.put(flightId, sum.longValue());
      }
    }
    return counts;
  }

  private static FlightSummary toSummary(FlightEntity entity, long reservedSeats) {
    AirlineEntity airline = entity.getAirline();
    RouteEntity route = entity.getRoute();
    AirportEntity origin = route.getOriginAirport();
    AirportEntity destination = route.getDestinationAirport();
    int seatCapacity = entity.getSeatCapacity();
    int availableSeats = (int) Math.max(0L, Math.min(seatCapacity, seatCapacity - reservedSeats));
    return new FlightSummary(
        entity.getFlightId(),
        entity.getFlightNumber(),
        airline.getAirlineCode(),
        airline.getName(),
        origin.getAirportCode(),
        origin.getDisplayName(),
        ZoneId.of(origin.getTimeZoneId()),
        destination.getAirportCode(),
        destination.getDisplayName(),
        ZoneId.of(destination.getTimeZoneId()),
        entity.getDepartureAtUtc(),
        entity.getArrivalAtUtc(),
        entity.getFareMinor(),
        entity.getFareCurrency(),
        seatCapacity,
        availableSeats);
  }
}
