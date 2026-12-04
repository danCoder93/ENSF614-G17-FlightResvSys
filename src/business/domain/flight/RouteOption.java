package business.domain.flight;

import java.time.ZoneId;
import java.util.Objects;

/** Reference summary of a directional airport route used during flight administration. */
public record RouteOption(
    long routeId,
    String originCode,
    String originName,
    ZoneId originTimeZone,
    String destinationCode,
    String destinationName,
    ZoneId destinationTimeZone,
    Long distanceMeters,
    boolean active) {
  public RouteOption {
    if (routeId <= 0) {
      throw new IllegalArgumentException("routeId must be positive");
    }
    originCode = requireNonBlank(originCode, "originCode");
    originName = requireNonBlank(originName, "originName");
    Objects.requireNonNull(originTimeZone, "originTimeZone");
    destinationCode = requireNonBlank(destinationCode, "destinationCode");
    destinationName = requireNonBlank(destinationName, "destinationName");
    Objects.requireNonNull(destinationTimeZone, "destinationTimeZone");
    if (distanceMeters != null && distanceMeters <= 0) {
      throw new IllegalArgumentException("distanceMeters must be positive when supplied");
    }
  }

  private static String requireNonBlank(String value, String field) {
    Objects.requireNonNull(value, field);
    String trimmed = value.trim();
    if (trimmed.isEmpty()) {
      throw new IllegalArgumentException(field + " must not be blank");
    }
    return trimmed;
  }
}
