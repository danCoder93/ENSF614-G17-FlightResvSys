package business.application.access;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.AccountStatus;
import business.domain.account.UserRole;
import business.interfaces.access.CurrentSession;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class RegistrationServiceTest {
  @Test
  void commandOwnsDefensiveSecretCopiesAndClearsThemOnClose() {
    char[] suppliedPassword = "a sufficiently long password".toCharArray();
    char[] suppliedConfirmation = suppliedPassword.clone();
    var command =
        new RegistrationService.Command(
            "Casey",
            "Customer",
            "casey@example.test",
            suppliedPassword,
            suppliedConfirmation,
            null);
    Arrays.fill(suppliedPassword, 'x');
    Arrays.fill(suppliedConfirmation, 'y');
    char[] firstCopy = command.passwordCopy();
    assertArrayEquals("a sufficiently long password".toCharArray(), firstCopy);
    Arrays.fill(firstCopy, 'z');
    assertArrayEquals("a sufficiently long password".toCharArray(), command.passwordCopy());
    assertFalse(command.toString().contains("password"));
    assertFalse(command.toString().contains("Casey"));

    command.close();
    command.close();
    assertThrows(IllegalStateException.class, command::passwordCopy);
    assertThrows(IllegalStateException.class, command::confirmationCopy);
  }

  @Test
  void publicRegistrationCreatesCustomerAccountAndProfileInOneTransactionWithoutLogin() {
    var store = new AccessServiceFixtures.Store();
    var boundary = new AccessServiceFixtures.Boundary(store);
    var passwords = new AccessServiceFixtures.Passwords(boundary);
    var session = new SessionManager();
    var service = registrationService(boundary, passwords, session);
    var command = command("New@Example.Test", 15, 15);

    var receipt = service.register(command);

    assertEquals("new@example.test", receipt.emailNormalized());
    assertEquals(1, store.accountCount());
    assertEquals(1, store.customerCount());
    assertEquals(
        UserRole.CUSTOMER, store.accounts().findById(receipt.accountId()).orElseThrow().role());
    assertEquals(
        "new@example.test",
        store
            .customers()
            .findByAccountId(receipt.accountId())
            .orElseThrow()
            .details()
            .contactEmail());
    assertEquals("p".repeat(15), passwords.encodedInputs.get(0));
    assertFalse(boundary.active);
    assertTrue(session.principal().isEmpty());
    command.close();
  }

  @Test
  void bothRegistrationPathsEnforceTheFifteenTo128CodePointBoundary() {
    var store = new AccessServiceFixtures.Store();
    var agent =
        store.addAccount(
            "agent@example.test", "verifier", UserRole.FLIGHT_AGENT, AccountStatus.ACTIVE);
    store.addCustomer(
        agent.accountId(),
        new business.domain.customer.PersonalDetails(
            "Flight", "Agent", "agent@example.test", null));
    store.addStaff(agent.accountId(), "EMP-000001");
    var session = new SessionManager();
    long attempt = session.beginLoginAttempt();
    session.establishIfCurrent(
        attempt, new AuthenticatedPrincipal(agent.accountId(), UserRole.FLIGHT_AGENT));
    var boundary = new AccessServiceFixtures.Boundary(store);
    var passwords = new AccessServiceFixtures.Passwords(boundary);
    var service = registrationService(boundary, passwords, session);

    for (int length : new int[] {14, 15, 128, 129}) {
      RegistrationService.Command selfCommand =
          command("self" + length + "@example.test", length, length);
      RegistrationService.Command assistedCommand =
          command("assisted" + length + "@example.test", length, length);
      if (length == 14 || length == 129) {
        assertThrows(AccessFailure.class, () -> service.register(selfCommand));
        assertThrows(AccessFailure.class, () -> service.registerAssisted(assistedCommand));
      } else {
        var selfReceipt = service.register(selfCommand);
        var assistedReceipt = service.registerAssisted(assistedCommand);
        assertEquals(
            UserRole.CUSTOMER,
            store.accounts().findById(selfReceipt.accountId()).orElseThrow().role());
        assertEquals(
            UserRole.CUSTOMER,
            store.accounts().findById(assistedReceipt.accountId()).orElseThrow().role());
      }
      selfCommand.close();
      assistedCommand.close();
    }
    assertEquals(4, passwords.encodeCalls);
    assertEquals(5, store.accountCount());
    assertEquals(UserRole.FLIGHT_AGENT, session.requirePrincipal().role());
  }

  @Test
  void confirmsExactPasswordAndRejectsCustomerFromAssistedCreationBeforeHashing() {
    var store = new AccessServiceFixtures.Store();
    var customer =
        store.addAccount(
            "customer@example.test", "verifier", UserRole.CUSTOMER, AccountStatus.ACTIVE);
    store.addCustomer(
        customer.accountId(),
        new business.domain.customer.PersonalDetails("A", "B", "customer@example.test", null));
    var session = new SessionManager();
    long attempt = session.beginLoginAttempt();
    var principal = new AuthenticatedPrincipal(customer.accountId(), UserRole.CUSTOMER);
    session.establishIfCurrent(attempt, principal);
    var boundary = new AccessServiceFixtures.Boundary(store);
    var passwords = new AccessServiceFixtures.Passwords(boundary);
    var service = registrationService(boundary, passwords, session);

    var mismatch = command("mismatch@example.test", 15, 14);
    assertThrows(AccessFailure.class, () -> service.register(mismatch));
    assertThrows(
        AccessFailure.class,
        () -> service.registerAssisted(command("assisted@example.test", 15, 15)));
    assertEquals(0, passwords.encodeCalls);
    assertEquals(principal, session.requirePrincipal());
  }

  @Test
  void registerDoesNotMutateCallerPasswordBuffers() {
    var store = new AccessServiceFixtures.Store();
    var boundary = new AccessServiceFixtures.Boundary(store);
    var passwords = new AccessServiceFixtures.Passwords(boundary);
    var service = registrationService(boundary, passwords, new SessionManager());
    char[] supplied = "correct horse battery staple".toCharArray();
    char[] confirmation = supplied.clone();
    var command =
        new RegistrationService.Command("A", "B", "a@example.test", supplied, confirmation, null);

    service.register(command);

    assertArrayEquals("correct horse battery staple".toCharArray(), supplied);
    assertArrayEquals("correct horse battery staple".toCharArray(), confirmation);
    command.close();
  }

  private static RegistrationService registrationService(
      AccessServiceFixtures.Boundary boundary,
      AccessServiceFixtures.Passwords passwords,
      CurrentSession session) {
    return new RegistrationService(
        boundary,
        passwords,
        session,
        new AuthorizationPolicy(),
        Clock.fixed(Instant.parse("2026-11-21T10:00:00Z"), ZoneOffset.UTC));
  }

  private static RegistrationService.Command command(
      String email, int passwordLength, int confirmationLength) {
    char[] password = repeatCodePoints('p', passwordLength);
    char[] confirmation = repeatCodePoints('p', confirmationLength);
    return new RegistrationService.Command("New", "Person", email, password, confirmation, "  ");
  }

  private static char[] repeatCodePoints(char character, int count) {
    return String.valueOf(character).repeat(count).toCharArray();
  }
}
