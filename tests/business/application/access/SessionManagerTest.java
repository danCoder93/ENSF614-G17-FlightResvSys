package business.application.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import org.junit.jupiter.api.Test;

class SessionManagerTest {
  @Test
  void aNewLoginAttemptInvalidatesAnyOlderAttempt() {
    SessionManager session = new SessionManager();

    long older = session.beginLoginAttempt();
    long newer = session.beginLoginAttempt();

    assertTrue(newer > older);
    assertFalse(
        session.establishIfCurrent(older, new AuthenticatedPrincipal(1, UserRole.CUSTOMER)));
    assertTrue(session.establishIfCurrent(newer, new AuthenticatedPrincipal(1, UserRole.CUSTOMER)));
    assertEquals(newer, session.generation());
  }

  @Test
  void logoutClearsPrincipalAndInvalidatesAnOutstandingAttempt() {
    SessionManager session = new SessionManager();
    long attempt = session.beginLoginAttempt();

    session.clear();

    assertTrue(session.principal().isEmpty());
    assertTrue(session.generation() > attempt);
    assertFalse(
        session.establishIfCurrent(attempt, new AuthenticatedPrincipal(7, UserRole.FLIGHT_AGENT)));
  }

  @Test
  void authenticatedSessionCannotBeReplacedByAnotherLoginAttempt() {
    SessionManager session = new SessionManager();
    long attempt = session.beginLoginAttempt();
    var principal = new AuthenticatedPrincipal(9, UserRole.SYSTEM_ADMINISTRATOR);
    assertTrue(session.establishIfCurrent(attempt, principal));

    assertThrows(AccessFailure.class, session::beginLoginAttempt);
    assertEquals(principal, session.requirePrincipal());
  }

  @Test
  void currentIdentityCheckRejectsAnOldGenerationAfterTheSameAccountSignsInAgain() {
    SessionManager session = new SessionManager();
    var principal = new AuthenticatedPrincipal(7, UserRole.CUSTOMER);
    long firstGeneration = session.beginLoginAttempt();
    assertTrue(session.establishIfCurrent(firstGeneration, principal));
    assertTrue(session.isCurrent(firstGeneration, principal));

    session.clear();
    long secondGeneration = session.beginLoginAttempt();
    assertTrue(session.establishIfCurrent(secondGeneration, principal));
    assertTrue(session.isCurrent(secondGeneration, principal));
    assertFalse(session.isCurrent(firstGeneration, principal));
  }
}
