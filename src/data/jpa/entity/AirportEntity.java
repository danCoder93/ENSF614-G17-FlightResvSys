package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Objects;

/** Reference airport data used by routes and local-date flight searches. */
@Entity
@Table(name = "airport")
public class AirportEntity {
  @Id
  @Column(name = "airport_code", nullable = false, length = 3, columnDefinition = "TEXT")
  private String airportCode;

  @Column(name = "display_name", nullable = false, length = 120, columnDefinition = "TEXT")
  private String displayName;

  @Column(name = "time_zone_id", nullable = false, length = 100, columnDefinition = "TEXT")
  private String timeZoneId;

  protected AirportEntity() {}

  public AirportEntity(String airportCode, String displayName, String timeZoneId) {
    this.airportCode = Objects.requireNonNull(airportCode, "airportCode");
    this.displayName = Objects.requireNonNull(displayName, "displayName");
    this.timeZoneId = Objects.requireNonNull(timeZoneId, "timeZoneId");
  }

  public String getAirportCode() {
    return airportCode;
  }

  public String getDisplayName() {
    return displayName;
  }

  public void setDisplayName(String displayName) {
    this.displayName = Objects.requireNonNull(displayName, "displayName");
  }

  public String getTimeZoneId() {
    return timeZoneId;
  }

  public void setTimeZoneId(String timeZoneId) {
    this.timeZoneId = Objects.requireNonNull(timeZoneId, "timeZoneId");
  }
}
