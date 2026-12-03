package data.jpa.flight;

import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSummary;
import business.domain.flight.RouteOption;
import business.interfaces.flight.FlightAdminRepository;
import data.jpa.entity.AircraftEntity;
import data.jpa.entity.AirlineEntity;
import data.jpa.entity.AirportEntity;
import data.jpa.entity.FlightEntity;
import data.jpa.entity.ResourceStatus;
import data.jpa.entity.RouteEntity;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

// Adapter Pattern - Adapter
/** JPA adapter for administrator flight creation and active reference-data queries. */
public final class JpaFlightAdminRepository implements FlightAdminRepository {
  private final EntityManager entityManager;

  public JpaFlightAdminRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public List<AirlineOption> findActiveAirlines() {
    return entityManager
        .createQuery(
            "SELECT a FROM AirlineEntity a WHERE a.active = true ORDER BY a.name ASC, a.airlineCode ASC",
            AirlineEntity.class)
        .getResultList()
        .stream()
        .map(JpaFlightAdminRepository::toAirlineOption)
        .toList();
  }

  @Override
  public List<RouteOption> findActiveRoutes() {
    return entityManager
        .createQuery(
            "SELECT r FROM RouteEntity r "
                + "JOIN FETCH r.originAirport o "
                + "JOIN FETCH r.destinationAirport d "
                + "WHERE r.routeStatus = :active "
                + "ORDER BY o.airportCode ASC, d.airportCode ASC, r.routeId ASC",
            RouteEntity.class)
        .setParameter("active", ResourceStatus.ACTIVE)
        .getResultList()
        .stream()
        .map(JpaFlightAdminRepository::toRouteOption)
        .toList();
  }

  @Override
  public List<AircraftOption> findActiveAircraft() {
    return entityManager
        .createQuery(
            "SELECT a FROM AircraftEntity a "
                + "WHERE a.aircraftStatus = :active "
                + "ORDER BY a.model ASC, a.registrationCode ASC, a.aircraftId ASC",
            AircraftEntity.class)
        .setParameter("active", ResourceStatus.ACTIVE)
        .getResultList()
        .stream()
        .map(JpaFlightAdminRepository::toAircraftOption)
        .toList();
  }

  @Override
  public Optional<AirlineOption> findAirlineById(long airlineId) {
    if (airlineId <= 0) {
      return Optional.empty();
    }
    return Optional.ofNullable(entityManager.find(AirlineEntity.class, airlineId))
        .map(JpaFlightAdminRepository::toAirlineOption);
  }

  @Override
  public Optional<RouteOption> findRouteById(long routeId) {
    if (routeId <= 0) {
      return Optional.empty();
    }
    List<RouteEntity> matches =
        entityManager
            .createQuery(
                "SELECT r FROM RouteEntity r "
                    + "JOIN FETCH r.originAirport "
                    + "JOIN FETCH r.destinationAirport "
                    + "WHERE r.routeId = :routeId",
                RouteEntity.class)
            .setParameter("routeId", routeId)
            .getResultList();
    return matches.isEmpty() ? Optional.empty() : Optional.of(toRouteOption(matches.getFirst()));
  }

  @Override
  public Optional<AircraftOption> findAircraftById(long aircraftId) {
    if (aircraftId <= 0) {
      return Optional.empty();
    }
    return Optional.ofNullable(entityManager.find(AircraftEntity.class, aircraftId))
        .map(JpaFlightAdminRepository::toAircraftOption);
  }

  @Override
  public boolean existsFlight(long airlineId, String flightNumber, Instant departureAtUtc) {
    Long count =
        entityManager
            .createQuery(
                "SELECT COUNT(f) FROM FlightEntity f "
                    + "WHERE f.airline.airlineId = :airlineId "
                    + "AND f.flightNumber = :flightNumber "
                    + "AND f.departureAtUtc = :departureAtUtc",
                Long.class)
            .setParameter("airlineId", airlineId)
            .setParameter("flightNumber", flightNumber)
            .setParameter("departureAtUtc", departureAtUtc)
            .getSingleResult();
    return count != null && count > 0;
  }

  @Override
  public FlightDetails createFlight(FlightCreateCommand command) {
    Objects.requireNonNull(command, "command");
    AirlineEntity airline =
        Objects.requireNonNull(
            entityManager.find(AirlineEntity.class, command.airlineId()), "airline");
    RouteEntity route =
        entityManager
            .createQuery(
                "SELECT r FROM RouteEntity r "
                    + "JOIN FETCH r.originAirport "
                    + "JOIN FETCH r.destinationAirport "
                    + "WHERE r.routeId = :routeId",
                RouteEntity.class)
            .setParameter("routeId", command.routeId())
            .getSingleResult();
    AircraftEntity aircraft =
        Objects.requireNonNull(
            entityManager.find(AircraftEntity.class, command.aircraftId()), "aircraft");

    FlightEntity entity =
        new FlightEntity(
            command.flightNumber(),
            airline,
            route,
            aircraft,
            command.seatCapacity(),
            command.departureAtUtc(),
            command.arrivalAtUtc(),
            command.fareMinor(),
            command.fareCurrency());
    entityManager.persist(entity);
    entityManager.flush();

    AirportEntity origin = route.getOriginAirport();
    AirportEntity destination = route.getDestinationAirport();
    FlightSummary summary =
        new FlightSummary(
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
            entity.getSeatCapacity(),
            entity.getSeatCapacity());
    return new FlightDetails(
        summary,
        aircraft.getModel(),
        aircraft.getRegistrationCode(),
        route.getDistanceMeters(),
        FlightScheduleStatus.SCHEDULED);
  }

  private static AirlineOption toAirlineOption(AirlineEntity entity) {
    return new AirlineOption(
        entity.getAirlineId(),
        entity.getAirlineCode(),
        entity.getName(),
        Boolean.TRUE.equals(entity.isActive()));
  }

  private static RouteOption toRouteOption(RouteEntity entity) {
    AirportEntity origin = entity.getOriginAirport();
    AirportEntity destination = entity.getDestinationAirport();
    return new RouteOption(
        entity.getRouteId(),
        origin.getAirportCode(),
        origin.getDisplayName(),
        ZoneId.of(origin.getTimeZoneId()),
        destination.getAirportCode(),
        destination.getDisplayName(),
        ZoneId.of(destination.getTimeZoneId()),
        entity.getDistanceMeters(),
        entity.getRouteStatus() == ResourceStatus.ACTIVE);
  }

  private static AircraftOption toAircraftOption(AircraftEntity entity) {
    return new AircraftOption(
        entity.getAircraftId(),
        entity.getModel(),
        entity.getRegistrationCode(),
        entity.getCapacity(),
        entity.getAircraftStatus() == ResourceStatus.ACTIVE);
  }
}
