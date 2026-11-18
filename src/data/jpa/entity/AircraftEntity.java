package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;

/** Physical aircraft reference data; flight offered capacity is a separate snapshot. */
@Entity
@Table(
    name = "aircraft",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_aircraft_registration_code",
            columnNames = "registration_code"))
public class AircraftEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "aircraft_id", nullable = false, columnDefinition = "INTEGER")
  private Long aircraftId;

  @Column(name = "registration_code", length = 32, columnDefinition = "TEXT")
  private String registrationCode;

  @Column(name = "model", nullable = false, length = 120, columnDefinition = "TEXT")
  private String model;

  @Column(name = "capacity", nullable = false, columnDefinition = "INTEGER")
  private Integer capacity;

  @Enumerated(EnumType.STRING)
  @Column(name = "aircraft_status", nullable = false, length = 16, columnDefinition = "TEXT")
  private ResourceStatus aircraftStatus = ResourceStatus.ACTIVE;

  protected AircraftEntity() {}

  public AircraftEntity(String model, Integer capacity) {
    this.model = Objects.requireNonNull(model, "model");
    this.capacity = Objects.requireNonNull(capacity, "capacity");
  }

  public AircraftEntity(String registrationCode, String model, Integer capacity) {
    this(model, capacity);
    this.registrationCode = Objects.requireNonNull(registrationCode, "registrationCode");
  }

  public Long getAircraftId() {
    return aircraftId;
  }

  public String getRegistrationCode() {
    return registrationCode;
  }

  public void setRegistrationCode(String registrationCode) {
    this.registrationCode = registrationCode;
  }

  public String getModel() {
    return model;
  }

  public void setModel(String model) {
    this.model = Objects.requireNonNull(model, "model");
  }

  public Integer getCapacity() {
    return capacity;
  }

  public void setCapacity(Integer capacity) {
    this.capacity = Objects.requireNonNull(capacity, "capacity");
  }

  public ResourceStatus getAircraftStatus() {
    return aircraftStatus;
  }

  public void retire() {
    aircraftStatus = ResourceStatus.RETIRED;
  }

  public void setAircraftStatus(ResourceStatus aircraftStatus) {
    this.aircraftStatus = Objects.requireNonNull(aircraftStatus, "aircraftStatus");
  }
}
