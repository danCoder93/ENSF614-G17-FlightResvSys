package business.domain.access;

import business.domain.account.UserRole;
import java.util.Objects;

/** Secret-free identity and role captured when a user signs in. */
public record AuthenticatedPrincipal(long accountId, UserRole role) {
  public AuthenticatedPrincipal {
    if (accountId <= 0) {
      throw new IllegalArgumentException("accountId must be positive");
    }
    Objects.requireNonNull(role, "role");
  }
}
