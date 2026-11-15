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
import java.util.Objects;

/** Immutable airport pair used to define bookable flight routes. */
@Entity
@Table(
    name = "route",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_route_origin_destination",
            columnNames = {"origin_airport_code", "destination_airport_code"}))
public class RouteEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "route_id", nullable = false, columnDefinition = "INTEGER")
  private Long routeId;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "origin_airport_code",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_route_origin_airport"))
  private AirportEntity originAirport;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "destination_airport_code",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_route_destination_airport"))
  private AirportEntity destinationAirport;

  @Column(name = "distance_m", columnDefinition = "INTEGER")
  private Long distanceMeters;

  @Enumerated(EnumType.STRING)
  @Column(name = "route_status", nullable = false, length = 16, columnDefinition = "TEXT")
  private ResourceStatus routeStatus = ResourceStatus.ACTIVE;

  protected RouteEntity() {}

  public RouteEntity(AirportEntity originAirport, AirportEntity destinationAirport) {
    this.originAirport = Objects.requireNonNull(originAirport, "originAirport");
    this.destinationAirport = Objects.requireNonNull(destinationAirport, "destinationAirport");
  }

  public Long getRouteId() {
    return routeId;
  }

  public AirportEntity getOriginAirport() {
    return originAirport;
  }

  public AirportEntity getDestinationAirport() {
    return destinationAirport;
  }

  public Long getDistanceMeters() {
    return distanceMeters;
  }

  public void setDistanceMeters(Long distanceMeters) {
    if (distanceMeters != null && distanceMeters <= 0) {
      throw new IllegalArgumentException("distanceMeters must be positive when supplied");
    }
    this.distanceMeters = distanceMeters;
  }

  public ResourceStatus getRouteStatus() {
    return routeStatus;
  }

  public void retire() {
    routeStatus = ResourceStatus.RETIRED;
  }

  public void setRouteStatus(ResourceStatus routeStatus) {
    this.routeStatus = Objects.requireNonNull(routeStatus, "routeStatus");
  }
}
