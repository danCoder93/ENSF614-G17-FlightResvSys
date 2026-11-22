package business.interfaces.access;

import business.domain.account.AccountStatus;
import business.domain.account.UserAccount;
import business.domain.account.UserRole;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AccountRepository {
  Optional<LoginCredential> findForAuthentication(String normalizedEmail);

  Optional<UserAccount> findById(long accountId);

  List<UserAccount> list();

  UserAccount insertCustomer(String normalizedEmail, String encodedVerifier, Instant now);

  UserAccount promote(long accountId, long expectedVersion, UserRole targetRole);

  /** Authentication-only projection; its textual representation never reveals the verifier. */
  record LoginCredential(
      long accountId, UserRole role, AccountStatus accountStatus, String encodedVerifier) {
    @Override
    public String toString() {
      return "LoginCredential[accountId="
          + accountId
          + ", role="
          + role
          + ", accountStatus="
          + accountStatus
          + ", encodedVerifier=<redacted>]";
    }
  }
}
