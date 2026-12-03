package presentation.access;

import business.domain.access.AuthenticatedPrincipal;
import java.util.List;

/** Pure role-to-section mapping used to build the shared authenticated window. */
public final class AccessNavigation {
  private AccessNavigation() {}

  public static List<Section> sectionsFor(AuthenticatedPrincipal principal) {
    if (principal == null) {
      return List.of();
    }
    return switch (principal.role()) {
      case CUSTOMER -> List.of(Section.MY_PROFILE, Section.FLIGHTS, Section.RESERVATIONS);
      case FLIGHT_AGENT ->
          List.of(
              Section.MY_PROFILE,
              Section.FLIGHTS,
              Section.SCHEDULES,
              Section.CUSTOMERS,
              Section.RESERVATIONS);
      case SYSTEM_ADMINISTRATOR ->
          List.of(
              Section.MY_PROFILE,
              Section.FLIGHTS,
              Section.SCHEDULES,
              Section.CUSTOMERS,
              Section.MANAGE_FLIGHTS,
              Section.MANAGE_USERS);
    };
  }

  public static boolean canLogout(AuthenticatedPrincipal principal, boolean mutationRunning) {
    return principal != null && !mutationRunning;
  }

  public enum Section {
    MY_PROFILE,
    FLIGHTS,
    SCHEDULES,
    CUSTOMERS,
    MANAGE_FLIGHTS,
    MANAGE_USERS,
    RESERVATIONS
  }
}
