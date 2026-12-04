package business.domain.flight;

import business.domain.access.AccessFailure;

/** Validated command for updating a route's distance or active/retired status. */
public record RouteUpdateCommand(long routeId, Long distanceMeters, boolean active) {
  public RouteUpdateCommand {
    if (routeId <= 0) {
      throw validation("route", "Select a valid route.");
    }
    if (distanceMeters != null && distanceMeters <= 0) {
      throw validation("distance", "Route distance must be a positive number.");
    }
  }

  private static AccessFailure validation(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }
}
