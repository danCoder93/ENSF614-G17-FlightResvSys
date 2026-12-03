package data.jpa.flight;

import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import business.interfaces.flight.FlightQueryRepository;
import data.jpa.entity.AircraftEntity;
import data.jpa.entity.AirlineEntity;
import data.jpa.entity.AirportEntity;
import data.jpa.entity.FlightEntity;
import data.jpa.entity.FlightStatus;
import data.jpa.entity.ReservationStatus;
import data.jpa.entity.RouteEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

// Adapter Pattern - Adapter
/** JPA adapter querying scheduled flights and computing available seat counts. */
public final class JpaFlightQueryRepository implements FlightQueryRepository {
  // Adapter Pattern - Adaptee
  private final EntityManager entityManager;

  public JpaFlightQueryRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public List<FlightSummary> searchScheduledFlights(FlightSearchCriteria criteria) {
    Objects.requireNonNull(criteria, "criteria");
    StringBuilder jpql =
        new StringBuilder(
            "SELECT f FROM FlightEntity f "
                + "JOIN FETCH f.airline a "
                + "JOIN FETCH f.route r "
                + "JOIN FETCH r.originAirport o "
                + "JOIN FETCH r.destinationAirport d "
                + "WHERE f.flightStatus = :status");
    if (criteria.origin() != null) {
      jpql.append(
          " AND (UPPER(o.airportCode) = :originUpper "
              + "OR (NOT EXISTS (SELECT 1 FROM AirportEntity ao "
              + "WHERE UPPER(ao.airportCode) = :originUpper) "
              + "AND LOWER(o.displayName) LIKE :originLike ESCAPE '\\'))");
    }
    if (criteria.destination() != null) {
      jpql.append(
          " AND (UPPER(d.airportCode) = :destinationUpper "
              + "OR (NOT EXISTS (SELECT 1 FROM AirportEntity ad "
              + "WHERE UPPER(ad.airportCode) = :destinationUpper) "
              + "AND LOWER(d.displayName) LIKE :destinationLike ESCAPE '\\'))");
    }
    if (criteria.airline() != null) {
      jpql.append(
          " AND (UPPER(a.airlineCode) = :airlineUpper "
              + "OR (NOT EXISTS (SELECT 1 FROM AirlineEntity aa "
              + "WHERE UPPER(aa.airlineCode) = :airlineUpper) "
              + "AND LOWER(a.name) LIKE :airlineLike ESCAPE '\\'))");
    }
    if (criteria.departureDate() != null) {
      jpql.append(" AND f.departureAtUtc >= :utcStart AND f.departureAtUtc < :utcEnd");
    }
    jpql.append(" ORDER BY f.departureAtUtc ASC, f.flightNumber ASC, f.flightId ASC");

    TypedQuery<FlightEntity> query =
        entityManager
            .createQuery(jpql.toString(), FlightEntity.class)
            .setParameter("status", FlightStatus.SCHEDULED);
    if (criteria.origin() != null) {
      query.setParameter("originUpper", criteria.origin().toUpperCase(Locale.ROOT));
      query.setParameter("originLike", toContainsLikePattern(criteria.origin()));
    }
    if (criteria.destination() != null) {
      query.setParameter("destinationUpper", criteria.destination().toUpperCase(Locale.ROOT));
      query.setParameter("destinationLike", toContainsLikePattern(criteria.destination()));
    }
    if (criteria.airline() != null) {
      query.setParameter("airlineUpper", criteria.airline().toUpperCase(Locale.ROOT));
      query.setParameter("airlineLike", toContainsLikePattern(criteria.airline()));
    }
    if (criteria.departureDate() != null) {
      Instant utcStart =
          criteria.departureDate().minusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
      Instant utcEnd =
          criteria.departureDate().plusDays(2).atStartOfDay().toInstant(ZoneOffset.UTC);
      query.setParameter("utcStart", utcStart);
      query.setParameter("utcEnd", utcEnd);
    }

    List<FlightEntity> flights = query.getResultList();
    if (criteria.departureDate() != null) {
      LocalDate targetDate = criteria.departureDate();
      flights =
          flights.stream()
              .filter(
                  entity -> {
                    ZoneId originZone =
                        ZoneId.of(entity.getRoute().getOriginAirport().getTimeZoneId());
                    return entity
                        .getDepartureAtUtc()
                        .atZone(originZone)
                        .toLocalDate()
                        .equals(targetDate);
                  })
              .toList();
    }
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

  @Override
  public Optional<FlightDetails> findFlightDetailsById(long flightId) {
    if (flightId <= 0) {
      return Optional.empty();
    }
    List<FlightEntity> matches =
        entityManager
            .createQuery(
                "SELECT f FROM FlightEntity f "
                    + "JOIN FETCH f.airline "
                    + "JOIN FETCH f.route r "
                    + "JOIN FETCH r.originAirport "
                    + "JOIN FETCH r.destinationAirport "
                    + "JOIN FETCH f.aircraft "
                    + "WHERE f.flightId = :flightId",
                FlightEntity.class)
            .setParameter("flightId", flightId)
            .getResultList();
    if (matches.isEmpty()) {
      return Optional.empty();
    }
    FlightEntity entity = matches.getFirst();
    long reservedSeats = findReservedSeatCountForFlight(flightId);
    AircraftEntity aircraft = entity.getAircraft();
    RouteEntity route = entity.getRoute();
    return Optional.of(
        new FlightDetails(
            toSummary(entity, reservedSeats),
            aircraft.getModel(),
            aircraft.getRegistrationCode(),
            route.getDistanceMeters(),
            toScheduleStatus(entity.getFlightStatus())));
  }

  private long findReservedSeatCountForFlight(long flightId) {
    Number total =
        entityManager
            .createQuery(
                "SELECT COALESCE(SUM(r.passengerCount), 0) "
                    + "FROM ReservationEntity r "
                    + "WHERE r.flight.flightId = :flightId AND r.status <> :cancelled",
                Number.class)
            .setParameter("flightId", flightId)
            .setParameter("cancelled", ReservationStatus.CANCELLED)
            .getSingleResult();
    return total == null ? 0L : total.longValue();
  }

  private static FlightScheduleStatus toScheduleStatus(FlightStatus status) {
    return switch (status) {
      case SCHEDULED -> FlightScheduleStatus.SCHEDULED;
      case CANCELLED -> FlightScheduleStatus.CANCELLED;
      case DEPARTED -> FlightScheduleStatus.DEPARTED;
      case COMPLETED -> FlightScheduleStatus.COMPLETED;
    };
  }

  private static String toContainsLikePattern(String term) {
    String lower = term.toLowerCase(Locale.ROOT);
    String escaped = lower.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    return "%" + escaped + "%";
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
