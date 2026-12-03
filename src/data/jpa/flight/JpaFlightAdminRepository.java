package data.jpa.flight;

import business.domain.flight.AircraftCreateCommand;
import business.domain.flight.AircraftOption;
import business.domain.flight.AircraftUpdateCommand;
import business.domain.flight.AirlineOption;
import business.domain.flight.AirportOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightEditData;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSummary;
import business.domain.flight.FlightUpdateCommand;
import business.domain.flight.RouteCreateCommand;
import business.domain.flight.RouteOption;
import business.domain.flight.RouteUpdateCommand;
import business.interfaces.flight.FlightAdminRepository;
import data.jpa.entity.AircraftEntity;
import data.jpa.entity.AirlineEntity;
import data.jpa.entity.AirportEntity;
import data.jpa.entity.FlightEntity;
import data.jpa.entity.FlightStatus;
import data.jpa.entity.ReservationAction;
import data.jpa.entity.ReservationEntity;
import data.jpa.entity.ReservationRevisionEntity;
import data.jpa.entity.ReservationStatus;
import data.jpa.entity.ResourceStatus;
import data.jpa.entity.RouteEntity;
import data.jpa.entity.UserAccountEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

// Adapter Pattern - Adapter
/** JPA adapter for administrator flight creation, updates, rescheduling, and reference lookups. */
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
  public List<AirportOption> findAllAirports() {
    return entityManager
        .createQuery(
            "SELECT a FROM AirportEntity a ORDER BY a.airportCode ASC", AirportEntity.class)
        .getResultList()
        .stream()
        .map(JpaFlightAdminRepository::toAirportOption)
        .toList();
  }

  @Override
  public boolean existsAirport(String airportCode) {
    return airportCode != null && entityManager.find(AirportEntity.class, airportCode) != null;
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
  public List<RouteOption> findAllRoutes() {
    return entityManager
        .createQuery(
            "SELECT r FROM RouteEntity r "
                + "JOIN FETCH r.originAirport o "
                + "JOIN FETCH r.destinationAirport d "
                + "ORDER BY o.airportCode ASC, d.airportCode ASC, r.routeId ASC",
            RouteEntity.class)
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
  public List<AircraftOption> findAllAircraft() {
    return entityManager
        .createQuery(
            "SELECT a FROM AircraftEntity a "
                + "ORDER BY a.model ASC, a.registrationCode ASC, a.aircraftId ASC",
            AircraftEntity.class)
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
  public Optional<FlightEditData> findFlightForEdit(long flightId) {
    if (flightId <= 0) {
      return Optional.empty();
    }
    FlightEntity entity = findManagedFlight(flightId);
    if (entity == null) {
      return Optional.empty();
    }
    long bookedSeats = findBookedSeatCount(flightId);
    AircraftOption currentAircraft = toAircraftOption(entity.getAircraft());
    List<AircraftOption> availableAircraft = new ArrayList<>(findActiveAircraft());
    boolean includesCurrent =
        availableAircraft.stream()
            .anyMatch(item -> item.aircraftId() == currentAircraft.aircraftId());
    if (!includesCurrent) {
      availableAircraft.add(currentAircraft);
    }
    return Optional.of(
        new FlightEditData(
            toDetails(entity, bookedSeats),
            entity.getAirline().getAirlineId(),
            currentAircraft.aircraftId(),
            entity.getVersion(),
            Math.toIntExact(bookedSeats),
            availableAircraft));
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
  public boolean existsOtherFlight(
      long excludeFlightId, long airlineId, String flightNumber, Instant departureAtUtc) {
    Long count =
        entityManager
            .createQuery(
                "SELECT COUNT(f) FROM FlightEntity f "
                    + "WHERE f.flightId <> :excludeFlightId "
                    + "AND f.airline.airlineId = :airlineId "
                    + "AND f.flightNumber = :flightNumber "
                    + "AND f.departureAtUtc = :departureAtUtc",
                Long.class)
            .setParameter("excludeFlightId", excludeFlightId)
            .setParameter("airlineId", airlineId)
            .setParameter("flightNumber", flightNumber)
            .setParameter("departureAtUtc", departureAtUtc)
            .getSingleResult();
    return count != null && count > 0;
  }

  @Override
  public boolean hasReservationReferences(long flightId) {
    Long reservationCount =
        entityManager
            .createQuery(
                "SELECT COUNT(r) FROM ReservationEntity r WHERE r.flight.flightId = :flightId",
                Long.class)
            .setParameter("flightId", flightId)
            .getSingleResult();
    if (reservationCount != null && reservationCount > 0) {
      return true;
    }
    Long revisionCount =
        entityManager
            .createQuery(
                "SELECT COUNT(rev) FROM ReservationRevisionEntity rev "
                    + "WHERE rev.flight.flightId = :flightId",
                Long.class)
            .setParameter("flightId", flightId)
            .getSingleResult();
    return revisionCount != null && revisionCount > 0;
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
    return toDetails(entity, 0L);
  }

  @Override
  public FlightDetails updateFlight(
      FlightUpdateCommand command,
      long actorAccountId,
      boolean itineraryChanged,
      Instant changedAtUtc) {
    Objects.requireNonNull(command, "command");
    Objects.requireNonNull(changedAtUtc, "changedAtUtc");
    FlightEntity entity = Objects.requireNonNull(findManagedFlight(command.flightId()), "flight");
    if (!entity.getAircraft().getAircraftId().equals(command.aircraftId())) {
      AircraftEntity replacementAircraft =
          Objects.requireNonNull(
              entityManager.find(AircraftEntity.class, command.aircraftId()), "aircraft");
      entity.setAircraft(replacementAircraft);
    }
    entity.setSeatCapacity(command.seatCapacity());
    entity.setFare(command.fareMinor(), command.fareCurrency());
    entity.setFlightStatus(toEntityStatus(command.status()));
    if (itineraryChanged) {
      entity.reschedule(command.departureAtUtc(), command.arrivalAtUtc());
      appendItineraryRevisions(entity.getFlightId(), actorAccountId, changedAtUtc);
    }
    entityManager.flush();
    long bookedSeats = findBookedSeatCount(entity.getFlightId());
    return toDetails(entity, bookedSeats);
  }

  @Override
  public void deleteFlight(long flightId) {
    FlightEntity entity = entityManager.find(FlightEntity.class, flightId);
    if (entity != null) {
      entityManager.remove(entity);
      entityManager.flush();
    }
  }

  @Override
  public boolean existsRoute(String originCode, String destinationCode) {
    Long count =
        entityManager
            .createQuery(
                "SELECT COUNT(r) FROM RouteEntity r "
                    + "WHERE r.originAirport.airportCode = :origin "
                    + "AND r.destinationAirport.airportCode = :destination",
                Long.class)
            .setParameter("origin", originCode)
            .setParameter("destination", destinationCode)
            .getSingleResult();
    return count != null && count > 0;
  }

  @Override
  public boolean existsAircraftRegistration(String registrationCode, Long excludeAircraftId) {
    if (registrationCode == null) {
      return false;
    }
    String jpql =
        excludeAircraftId == null
            ? "SELECT COUNT(a) FROM AircraftEntity a WHERE UPPER(a.registrationCode) = :code"
            : "SELECT COUNT(a) FROM AircraftEntity a "
                + "WHERE UPPER(a.registrationCode) = :code AND a.aircraftId <> :excludeId";
    TypedQuery<Long> query =
        entityManager
            .createQuery(jpql, Long.class)
            .setParameter("code", registrationCode.toUpperCase(Locale.ROOT));
    if (excludeAircraftId != null) {
      query.setParameter("excludeId", excludeAircraftId);
    }
    Long count = query.getSingleResult();
    return count != null && count > 0;
  }

  @Override
  public int findMaxScheduledSeatCapacityForAircraft(long aircraftId) {
    Integer maxCapacity =
        entityManager
            .createQuery(
                "SELECT MAX(f.seatCapacity) FROM FlightEntity f "
                    + "WHERE f.aircraft.aircraftId = :aircraftId AND f.flightStatus = :scheduled",
                Integer.class)
            .setParameter("aircraftId", aircraftId)
            .setParameter("scheduled", FlightStatus.SCHEDULED)
            .getSingleResult();
    return maxCapacity == null ? 0 : maxCapacity;
  }

  @Override
  public RouteOption createRoute(RouteCreateCommand command) {
    Objects.requireNonNull(command, "command");
    AirportEntity origin =
        Objects.requireNonNull(
            entityManager.find(AirportEntity.class, command.originCode()), "originAirport");
    AirportEntity destination =
        Objects.requireNonNull(
            entityManager.find(AirportEntity.class, command.destinationCode()),
            "destinationAirport");
    RouteEntity entity = new RouteEntity(origin, destination);
    entity.setDistanceMeters(command.distanceMeters());
    entityManager.persist(entity);
    entityManager.flush();
    return toRouteOption(entity);
  }

  @Override
  public RouteOption updateRoute(RouteUpdateCommand command) {
    Objects.requireNonNull(command, "command");
    RouteEntity entity =
        entityManager
            .createQuery(
                "SELECT r FROM RouteEntity r "
                    + "JOIN FETCH r.originAirport "
                    + "JOIN FETCH r.destinationAirport "
                    + "WHERE r.routeId = :routeId",
                RouteEntity.class)
            .setParameter("routeId", command.routeId())
            .getSingleResult();
    entity.setDistanceMeters(command.distanceMeters());
    entity.setRouteStatus(command.active() ? ResourceStatus.ACTIVE : ResourceStatus.RETIRED);
    entityManager.flush();
    return toRouteOption(entity);
  }

  @Override
  public AircraftOption createAircraft(AircraftCreateCommand command) {
    Objects.requireNonNull(command, "command");
    AircraftEntity entity = new AircraftEntity(command.model(), command.capacity());
    entity.setRegistrationCode(command.registrationCode());
    entityManager.persist(entity);
    entityManager.flush();
    return toAircraftOption(entity);
  }

  @Override
  public AircraftOption updateAircraft(AircraftUpdateCommand command) {
    Objects.requireNonNull(command, "command");
    AircraftEntity entity =
        Objects.requireNonNull(
            entityManager.find(AircraftEntity.class, command.aircraftId()), "aircraft");
    entity.setModel(command.model());
    entity.setRegistrationCode(command.registrationCode());
    entity.setCapacity(command.capacity());
    entity.setAircraftStatus(command.active() ? ResourceStatus.ACTIVE : ResourceStatus.RETIRED);
    entityManager.flush();
    return toAircraftOption(entity);
  }

  private static AirportOption toAirportOption(AirportEntity entity) {
    return new AirportOption(
        entity.getAirportCode(), entity.getDisplayName(), ZoneId.of(entity.getTimeZoneId()));
  }

  private void appendItineraryRevisions(long flightId, long actorAccountId, Instant changedAtUtc) {
    List<ReservationEntity> activeReservations =
        entityManager
            .createQuery(
                "SELECT r FROM ReservationEntity r "
                    + "WHERE r.flight.flightId = :flightId AND r.status <> :cancelled "
                    + "ORDER BY r.reservationId ASC",
                ReservationEntity.class)
            .setParameter("flightId", flightId)
            .setParameter("cancelled", ReservationStatus.CANCELLED)
            .getResultList();
    if (activeReservations.isEmpty()) {
      return;
    }
    UserAccountEntity actor = entityManager.getReference(UserAccountEntity.class, actorAccountId);
    for (ReservationEntity reservation : activeReservations) {
      reservation.recordFlightItineraryChange();
      ReservationRevisionEntity snapshot =
          ReservationRevisionEntity.snapshot(
              reservation, actor, ReservationAction.MODIFIED, changedAtUtc);
      entityManager.persist(snapshot);
    }
  }

  private FlightEntity findManagedFlight(long flightId) {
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
    return matches.isEmpty() ? null : matches.getFirst();
  }

  private long findBookedSeatCount(long flightId) {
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

  private static FlightDetails toDetails(FlightEntity entity, long bookedSeats) {
    AirlineEntity airline = entity.getAirline();
    RouteEntity route = entity.getRoute();
    AirportEntity origin = route.getOriginAirport();
    AirportEntity destination = route.getDestinationAirport();
    AircraftEntity aircraft = entity.getAircraft();
    int seatCapacity = entity.getSeatCapacity();
    int availableSeats = (int) Math.max(0L, Math.min(seatCapacity, seatCapacity - bookedSeats));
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
            seatCapacity,
            availableSeats);
    return new FlightDetails(
        summary,
        aircraft.getModel(),
        aircraft.getRegistrationCode(),
        route.getDistanceMeters(),
        toScheduleStatus(entity.getFlightStatus()));
  }

  private static FlightScheduleStatus toScheduleStatus(FlightStatus status) {
    return switch (status) {
      case SCHEDULED -> FlightScheduleStatus.SCHEDULED;
      case CANCELLED -> FlightScheduleStatus.CANCELLED;
      case DEPARTED -> FlightScheduleStatus.DEPARTED;
      case COMPLETED -> FlightScheduleStatus.COMPLETED;
    };
  }

  private static FlightStatus toEntityStatus(FlightScheduleStatus status) {
    return switch (status) {
      case SCHEDULED -> FlightStatus.SCHEDULED;
      case CANCELLED -> FlightStatus.CANCELLED;
      case DEPARTED -> FlightStatus.DEPARTED;
      case COMPLETED -> FlightStatus.COMPLETED;
    };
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
