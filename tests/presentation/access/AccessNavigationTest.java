package presentation.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import org.junit.jupiter.api.Test;

class AccessNavigationTest {
  @Test
  void eachRoleSeesOnlyItsPermittedSections() {
    assertEquals(
        java.util.List.of(
            AccessNavigation.Section.MY_PROFILE,
            AccessNavigation.Section.FLIGHTS,
            AccessNavigation.Section.RESERVATIONS),
        AccessNavigation.sectionsFor(new AuthenticatedPrincipal(1, UserRole.CUSTOMER)));
    assertEquals(
        java.util.List.of(
            AccessNavigation.Section.MY_PROFILE,
            AccessNavigation.Section.FLIGHTS,
            AccessNavigation.Section.SCHEDULES,
            AccessNavigation.Section.CUSTOMERS,
            AccessNavigation.Section.RESERVATIONS),
        AccessNavigation.sectionsFor(new AuthenticatedPrincipal(2, UserRole.FLIGHT_AGENT)));
    assertEquals(
        java.util.List.of(
            AccessNavigation.Section.MY_PROFILE,
            AccessNavigation.Section.FLIGHTS,
            AccessNavigation.Section.SCHEDULES,
            AccessNavigation.Section.CUSTOMERS,
            AccessNavigation.Section.MANAGE_FLIGHTS,
            AccessNavigation.Section.MANAGE_USERS),
        AccessNavigation.sectionsFor(new AuthenticatedPrincipal(3, UserRole.SYSTEM_ADMINISTRATOR)));
    assertTrue(AccessNavigation.sectionsFor(null).isEmpty());
  }

  @Test
  void logoutIsAvailableOnlyForAnAuthenticatedIdleSession() {
    var customer = new AuthenticatedPrincipal(1, UserRole.CUSTOMER);

    assertFalse(AccessNavigation.canLogout(null, false));
    assertFalse(AccessNavigation.canLogout(customer, true));
    assertTrue(AccessNavigation.canLogout(customer, false));
  }
}
