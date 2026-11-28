package business.application.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.AccountStatus;
import business.domain.account.EmployeeNumbers;
import business.domain.account.UserRole;
import business.domain.customer.PersonalDetails;
import org.junit.jupiter.api.Test;

class RoleManagementServiceTest {
  @Test
  void adminCanPerformAllUpwardTransitionsAndStaffNumberIsCreatedOnlyOnce() {
    for (UserRole firstPromotion :
        new UserRole[] {UserRole.FLIGHT_AGENT, UserRole.SYSTEM_ADMINISTRATOR}) {
      var store = customerWithAdmin();
      var service = service(new AccessServiceFixtures.Boundary(store));
      var before = store.accounts().findById(1).orElseThrow();
      var beforeProfile = store.customers().findByAccountId(1).orElseThrow();

      var promoted = service.promote(1, before.version(), firstPromotion);

      assertEquals(firstPromotion, promoted.role());
      assertEquals(before.accountId(), promoted.accountId());
      assertEquals(before.emailNormalized(), promoted.emailNormalized());
      assertEquals(beforeProfile, store.customers().findByAccountId(1).orElseThrow());
      assertEquals("EMP-000001", store.staff().findByAccountId(1).orElseThrow().employeeNumber());

      if (firstPromotion == UserRole.FLIGHT_AGENT) {
        var administrator = service.promote(1, promoted.version(), UserRole.SYSTEM_ADMINISTRATOR);
        assertEquals(UserRole.SYSTEM_ADMINISTRATOR, administrator.role());
        assertEquals("EMP-000001", store.staff().findByAccountId(1).orElseThrow().employeeNumber());
      }
    }
  }

  @Test
  void nonAdministratorCannotListOrPromoteAndInvalidTransitionsWriteNothing() {
    var store = customerWithAdmin();
    var customer =
        new RoleManagementService(
            new AccessServiceFixtures.Boundary(store),
            authenticated(1, UserRole.CUSTOMER),
            new AuthorizationPolicy());

    assertThrows(AccessFailure.class, customer::listAccounts);
    assertThrows(AccessFailure.class, () -> customer.promote(2, 0, UserRole.SYSTEM_ADMINISTRATOR));
    assertEquals(UserRole.CUSTOMER, store.accounts().findById(1).orElseThrow().role());
    assertTrue(store.staff().findByAccountId(1).isEmpty());

    var admin = service(new AccessServiceFixtures.Boundary(store));
    assertEquals(3, admin.listAccounts().size());
    assertThrows(AccessFailure.class, () -> admin.promote(1, 0, UserRole.CUSTOMER));
    assertThrows(AccessFailure.class, () -> admin.promote(1, 0, null));
    assertThrows(AccessFailure.class, () -> admin.promote(2, 0, UserRole.FLIGHT_AGENT));
    assertEquals(UserRole.CUSTOMER, store.accounts().findById(1).orElseThrow().role());
    assertTrue(store.staff().findByAccountId(1).isEmpty());
  }

  @Test
  void stalePromotionDoesNotAllocateAnotherEmployeeNumberOrChangeTheRoleAgain() {
    var store = customerWithAdmin();
    var service = service(new AccessServiceFixtures.Boundary(store));
    var promoted = service.promote(1, 0, UserRole.FLIGHT_AGENT);

    AccessFailure stale =
        assertThrows(
            AccessFailure.class, () -> service.promote(1, 0, UserRole.SYSTEM_ADMINISTRATOR));

    assertEquals(AccessFailure.Code.STALE_EDIT, stale.code());
    assertEquals(UserRole.FLIGHT_AGENT, store.accounts().findById(1).orElseThrow().role());
    assertEquals(promoted.version(), store.accounts().findById(1).orElseThrow().version());
    assertEquals("EMP-000001", store.staff().findByAccountId(1).orElseThrow().employeeNumber());
  }

  @Test
  void targetSessionRemainsAtItsLoginTimeRoleUntilItSignsInAgain() {
    var store = customerWithAdmin();
    var targetSession = authenticated(1, UserRole.CUSTOMER);
    var adminService = service(new AccessServiceFixtures.Boundary(store));
    var customer = targetSession.requirePrincipal();

    adminService.promote(1, 0, UserRole.FLIGHT_AGENT);

    assertEquals(customer, targetSession.requirePrincipal());
    assertEquals(UserRole.CUSTOMER, targetSession.requirePrincipal().role());
  }

  private static AccessServiceFixtures.Store customerWithAdmin() {
    var store = new AccessServiceFixtures.Store();
    var customer =
        store.addAccount(
            "customer@example.test", "customer-verifier", UserRole.CUSTOMER, AccountStatus.ACTIVE);
    store.addCustomer(
        customer.accountId(),
        new PersonalDetails("Customer", "One", "customer@example.test", null));
    var agent =
        store.addAccount(
            "agent@example.test", "agent-verifier", UserRole.FLIGHT_AGENT, AccountStatus.ACTIVE);
    store.addCustomer(
        agent.accountId(), new PersonalDetails("Agent", "One", "agent@example.test", null));
    store.addStaff(agent.accountId(), EmployeeNumbers.forAccount(agent.accountId()));
    var administrator =
        store.addAccount(
            "admin@example.test",
            "admin-verifier",
            UserRole.SYSTEM_ADMINISTRATOR,
            AccountStatus.ACTIVE);
    store.addCustomer(
        administrator.accountId(), new PersonalDetails("Admin", "One", "admin@example.test", null));
    store.addStaff(
        administrator.accountId(), EmployeeNumbers.forAccount(administrator.accountId()));
    return store;
  }

  private static RoleManagementService service(AccessServiceFixtures.Boundary boundary) {
    return new RoleManagementService(
        boundary, authenticated(3, UserRole.SYSTEM_ADMINISTRATOR), new AuthorizationPolicy());
  }

  private static SessionManager authenticated(long accountId, UserRole role) {
    var session = new SessionManager();
    long attempt = session.beginLoginAttempt();
    session.establishIfCurrent(attempt, new AuthenticatedPrincipal(accountId, role));
    return session;
  }
}
