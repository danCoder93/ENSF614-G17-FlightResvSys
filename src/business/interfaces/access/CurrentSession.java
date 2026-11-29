package business.interfaces.access;

import business.domain.access.AuthenticatedPrincipal;
import java.util.Optional;

/** In-memory view of the current signed-in identity and asynchronous login generation. */
public interface CurrentSession {
  Optional<AuthenticatedPrincipal> principal();

  AuthenticatedPrincipal requirePrincipal();

  long generation();

  /** Atomically checks the login generation and principal snapshot. */
  boolean isCurrent(long generation, AuthenticatedPrincipal expectedPrincipal);
}
