package business.domain.account;

import java.time.Instant;
import java.util.Objects;

/** Immutable account data safe to expose outside authentication and persistence. */
public record UserAccount(
    long accountId,
    String emailNormalized,
    UserRole role,
    AccountStatus accountStatus,
    Instant createdAt,
    long version) {
  public UserAccount {
    if (accountId <= 0) {
      throw new IllegalArgumentException("accountId must be positive");
    }
    Objects.requireNonNull(emailNormalized, "emailNormalized");
    if (!emailNormalized.equals(EmailPolicy.normalizeLogin(emailNormalized))) {
      throw new IllegalArgumentException("emailNormalized must be canonical");
    }
    Objects.requireNonNull(role, "role");
    Objects.requireNonNull(accountStatus, "accountStatus");
    Objects.requireNonNull(createdAt, "createdAt");
    if (version < 0) {
      throw new IllegalArgumentException("version must not be negative");
    }
  }
}
