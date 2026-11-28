package business.application.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.AccountStatus;
import business.domain.account.UserRole;
import business.domain.customer.PersonalDetails;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class AuthenticationServiceTest {
  @Test
  void unknownWrongAndDisabledCredentialsShareGenericFailureAndBoundedKdfPath() {
    var store = customerStore();
    store.addAccount(
        "disabled@example.test", "disabled-verifier", UserRole.CUSTOMER, AccountStatus.DISABLED);
    var boundary = new AccessServiceFixtures.Boundary(store);
    var passwords = new AccessServiceFixtures.Passwords(boundary);
    passwords.verifyResult = false;
    var session = new SessionManager();
    var service = new AuthenticationService(boundary, passwords, session);

    AccessFailure unknown = loginFailure(service, "unknown@example.test");
    AccessFailure wrong = loginFailure(service, "customer@example.test");
    AccessFailure disabled = loginFailure(service, "disabled@example.test");

    assertEquals(AccessFailure.Code.INVALID_CREDENTIALS, unknown.code());
    assertEquals(unknown.getMessage(), wrong.getMessage());
    assertEquals(unknown.getMessage(), disabled.getMessage());
    assertEquals(2, passwords.dummyCalls);
    assertEquals(1, passwords.verifyCalls);
    assertTrue(session.principal().isEmpty());
  }

  @Test
  void validLoginChecksRequiredProfileDataAndCapturesLoginTimeRole() {
    var store = customerStore();
    var boundary = new AccessServiceFixtures.Boundary(store);
    var passwords = new AccessServiceFixtures.Passwords(boundary);
    var session = new SessionManager();
    var service = new AuthenticationService(boundary, passwords, session);

    long attempt = service.beginLoginAttempt();
    AuthenticatedPrincipal principal =
        service.login(attempt, " Customer@Example.Test ", passwords.expectedPassword.toCharArray());
    assertEquals(new AuthenticatedPrincipal(1, UserRole.CUSTOMER), principal);
    assertEquals(principal, session.requirePrincipal());
    assertEquals(attempt, session.generation());
    assertFalse(boundary.active);

    assertThrows(AccessFailure.class, service::beginLoginAttempt);
    assertEquals(principal, session.requirePrincipal());
  }

  @Test
  void loginRejectsMissingCustomerOrStaffProfileAsAccountDataFailure() {
    var store = new AccessServiceFixtures.Store();
    store.addAccount(
        "missing-customer@example.test", "verifier", UserRole.CUSTOMER, AccountStatus.ACTIVE);
    var staffAccount =
        store.addAccount(
            "missing-staff@example.test", "verifier", UserRole.FLIGHT_AGENT, AccountStatus.ACTIVE);
    store.addCustomer(
        staffAccount.accountId(),
        new PersonalDetails("Flight", "Agent", "missing-staff@example.test", null));
    var boundary = new AccessServiceFixtures.Boundary(store);
    var passwords = new AccessServiceFixtures.Passwords(boundary);
    var service = new AuthenticationService(boundary, passwords, new SessionManager());

    AccessFailure missingCustomer =
        assertThrows(
            AccessFailure.class,
            () ->
                service.login(
                    service.beginLoginAttempt(), "missing-customer@example.test", new char[0]));
    AccessFailure missingStaff =
        assertThrows(
            AccessFailure.class,
            () ->
                service.login(
                    service.beginLoginAttempt(), "missing-staff@example.test", new char[0]));

    assertEquals(AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE, missingCustomer.code());
    assertEquals(AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE, missingStaff.code());
    assertEquals(0, passwords.verifyCalls);
    assertEquals(0, passwords.dummyCalls);
  }

  @Test
  void logoutDuringVerificationPreventsTheDelayedLoginFromRestoringAccess() throws Exception {
    var store = customerStore();
    var boundary = new AccessServiceFixtures.Boundary(store);
    var passwords = new AccessServiceFixtures.Passwords(boundary);
    var verificationStarted = new CountDownLatch(1);
    var finishVerification = new CountDownLatch(1);
    passwords.duringVerify =
        () -> {
          verificationStarted.countDown();
          try {
            if (!finishVerification.await(5, TimeUnit.SECONDS)) {
              throw new AssertionError("verification test was not released");
            }
          } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError(exception);
          }
        };
    var session = new SessionManager();
    var service = new AuthenticationService(boundary, passwords, session);
    long attempt = service.beginLoginAttempt();
    try (var executor = Executors.newSingleThreadExecutor()) {
      var completion =
          executor.submit(
              () ->
                  service.login(
                      attempt, "customer@example.test", passwords.expectedPassword.toCharArray()));
      assertTrue(verificationStarted.await(5, TimeUnit.SECONDS));
      service.logout();
      finishVerification.countDown();
      var completionFailure =
          assertThrows(
              java.util.concurrent.ExecutionException.class,
              () -> completion.get(5, TimeUnit.SECONDS));
      assertTrue(completionFailure.getCause() instanceof AccessFailure);
      assertEquals(
          AccessFailure.Code.STALE_SESSION, ((AccessFailure) completionFailure.getCause()).code());
    }
    assertTrue(session.principal().isEmpty());
  }

  private static AccessFailure loginFailure(AuthenticationService service, String email) {
    return assertThrows(
        AccessFailure.class,
        () -> service.login(service.beginLoginAttempt(), email, "wrong password".toCharArray()));
  }

  private static AccessServiceFixtures.Store customerStore() {
    var store = new AccessServiceFixtures.Store();
    var account =
        store.addAccount(
            "customer@example.test", "customer-verifier", UserRole.CUSTOMER, AccountStatus.ACTIVE);
    store.addCustomer(
        account.accountId(),
        new PersonalDetails("Test", "Customer", "customer@example.test", null));
    return store;
  }
}
