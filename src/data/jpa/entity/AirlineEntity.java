package data.jpa.entity;

import data.jpa.BooleanIntegerConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Objects;

/** Airline reference data used in flight identity and search. */
@Entity
@Table(
    name = "airline",
    uniqueConstraints = @UniqueConstraint(name = "uq_airline_code", columnNames = "airline_code"))
public class AirlineEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "airline_id", nullable = false, columnDefinition = "INTEGER")
  private Long airlineId;

  @Column(name = "airline_code", nullable = false, length = 3, columnDefinition = "TEXT")
  private String airlineCode;

  @Column(name = "name", nullable = false, length = 120, columnDefinition = "TEXT")
  private String name;

  @Convert(converter = BooleanIntegerConverter.class)
  @Column(name = "active", nullable = false, columnDefinition = "INTEGER DEFAULT 1")
  private Boolean active = true;

  protected AirlineEntity() {}

  public AirlineEntity(String airlineCode, String name) {
    this.airlineCode = Objects.requireNonNull(airlineCode, "airlineCode");
    this.name = Objects.requireNonNull(name, "name");
    this.active = true;
  }

  public Long getAirlineId() {
    return airlineId;
  }

  public String getAirlineCode() {
    return airlineCode;
  }

  public void setAirlineCode(String airlineCode) {
    this.airlineCode = Objects.requireNonNull(airlineCode, "airlineCode");
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = Objects.requireNonNull(name, "name");
  }

  public Boolean isActive() {
    return active;
  }

  public void setActive(boolean active) {
    this.active = active;
  }
}
