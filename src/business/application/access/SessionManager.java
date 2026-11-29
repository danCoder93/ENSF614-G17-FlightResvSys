package business.application.access;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.interfaces.access.CurrentSession;
import java.util.Optional;

/** Thread-safe, process-local session state with generations for invalidating old work. */
public final class SessionManager implements CurrentSession {
  private long generation;
  private AuthenticatedPrincipal principal;

  @Override
  public synchronized Optional<AuthenticatedPrincipal> principal() {
    return Optional.ofNullable(principal);
  }

  @Override
  public synchronized AuthenticatedPrincipal requirePrincipal() {
    if (principal == null) {
      throw forbidden();
    }
    return principal;
  }

  @Override
  public synchronized long generation() {
    return generation;
  }

  @Override
  public synchronized boolean isCurrent(
      long expectedGeneration, AuthenticatedPrincipal expectedPrincipal) {
    return expectedPrincipal != null
        && generation == expectedGeneration
        && expectedPrincipal.equals(principal);
  }

  public synchronized long beginLoginAttempt() {
    if (principal != null) {
      throw forbidden();
    }
    generation = Math.incrementExact(generation);
    return generation;
  }

  public synchronized boolean establishIfCurrent(
      long attemptGeneration, AuthenticatedPrincipal authenticatedPrincipal) {
    if (authenticatedPrincipal == null || principal != null || attemptGeneration != generation) {
      return false;
    }
    principal = authenticatedPrincipal;
    return true;
  }

  public synchronized void clear() {
    principal = null;
    generation = Math.incrementExact(generation);
  }

  private static AccessFailure forbidden() {
    return new AccessFailure(AccessFailure.Code.FORBIDDEN, null, "You are not allowed to do that.");
  }
}
