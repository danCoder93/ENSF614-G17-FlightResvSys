package business.domain.access;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.account.UserRole;
import org.junit.jupiter.api.Test;

class AuthorizationPolicyTest {
  private final AuthorizationPolicy policy = new AuthorizationPolicy();

  @Test
  void customerCapabilitiesDoNotIncludeStaffReservationModification() {
    assertTrue(policy.allows(UserRole.CUSTOMER, Permission.CREATE_OWN_RESERVATION));
    assertTrue(policy.allows(UserRole.CUSTOMER, Permission.CANCEL_OWN_RESERVATION));
    assertFalse(policy.allows(UserRole.CUSTOMER, Permission.MODIFY_CUSTOMER_RESERVATION));
    assertFalse(policy.allows(UserRole.CUSTOMER, Permission.LIST_CUSTOMERS));
  }

  @Test
  void staffInheritsNonBookingCustomerCapabilitiesAndGetsStaffOperations() {
    assertTrue(policy.allows(UserRole.FLIGHT_AGENT, Permission.SEARCH_FLIGHTS));
    assertFalse(policy.allows(UserRole.FLIGHT_AGENT, Permission.CREATE_OWN_RESERVATION));
    assertFalse(policy.allows(UserRole.FLIGHT_AGENT, Permission.CANCEL_OWN_RESERVATION));
    assertTrue(policy.allows(UserRole.FLIGHT_AGENT, Permission.MODIFY_CUSTOMER_RESERVATION));
    assertTrue(policy.allows(UserRole.FLIGHT_AGENT, Permission.EDIT_CUSTOMER_PROFILE));
    assertFalse(policy.allows(UserRole.FLIGHT_AGENT, Permission.PROMOTE_ACCOUNTS));
  }

  @Test
  void administratorGetsStaffAndAdministrationOperations() {
    assertTrue(policy.allows(UserRole.SYSTEM_ADMINISTRATOR, Permission.EDIT_OWN_PROFILE));
    assertTrue(policy.allows(UserRole.SYSTEM_ADMINISTRATOR, Permission.EDIT_CUSTOMER_PROFILE));
    assertTrue(policy.allows(UserRole.SYSTEM_ADMINISTRATOR, Permission.PROMOTE_ACCOUNTS));
    assertTrue(policy.allows(UserRole.SYSTEM_ADMINISTRATOR, Permission.MANAGE_FLIGHTS));
    assertFalse(
        policy.allows(UserRole.SYSTEM_ADMINISTRATOR, Permission.MODIFY_CUSTOMER_RESERVATION));
    assertFalse(
        policy.allows(UserRole.SYSTEM_ADMINISTRATOR, Permission.VIEW_CUSTOMER_RESERVATIONS));
    assertFalse(policy.allows(UserRole.SYSTEM_ADMINISTRATOR, null));
    assertFalse(policy.allows(null, Permission.VIEW_OWN_PROFILE));
  }

  @Test
  void ownershipRequiresTheOwnActionPermissionAndCannotAuthorizeAnotherOwner() {
    var customer = new AuthenticatedPrincipal(1, UserRole.CUSTOMER);

    assertDoesNotThrow(
        () -> policy.requireOwnerAndPermission(customer, 1, Permission.CREATE_OWN_RESERVATION));
    assertThrows(
        AccessFailure.class,
        () -> policy.requireOwnerAndPermission(customer, 2, Permission.CREATE_OWN_RESERVATION));
    assertThrows(
        AccessFailure.class,
        () ->
            policy.requireOwnerAndPermission(customer, 1, Permission.MODIFY_CUSTOMER_RESERVATION));
  }

  @Test
  void staffCannotCancelEvenTheirOwnBookings() {
    var agent = new AuthenticatedPrincipal(10, UserRole.FLIGHT_AGENT);

    assertThrows(
        AccessFailure.class,
        () -> policy.requireOwnerAndPermission(agent, 10, Permission.CANCEL_OWN_RESERVATION));
    assertThrows(
        AccessFailure.class,
        () -> policy.requireOwnerAndPermission(agent, 11, Permission.CANCEL_OWN_RESERVATION));
    assertTrue(policy.allows(agent.role(), Permission.MODIFY_CUSTOMER_RESERVATION));
  }

  @Test
  void loggedOutOrUnownedProfileAccessIsDeniedUnlessStaffPermissionIsExplicit() {
    assertFalse(policy.allows(null, Permission.VIEW_OWN_PROFILE));
    assertThrows(
        AccessFailure.class,
        () -> policy.requireOwnerAndPermission(null, 1, Permission.VIEW_OWN_PROFILE));

    var customer = new AuthenticatedPrincipal(1, UserRole.CUSTOMER);
    var agent = new AuthenticatedPrincipal(2, UserRole.FLIGHT_AGENT);
    assertThrows(
        AccessFailure.class,
        () -> policy.requireOwnerAndPermission(customer, 2, Permission.VIEW_OWN_PROFILE));
    assertTrue(policy.allows(agent.role(), Permission.VIEW_CUSTOMER_PROFILE));
    assertFalse(policy.allows(UserRole.CUSTOMER, Permission.VIEW_CUSTOMER_PROFILE));
  }
}
