package data.jpa.access;

import business.domain.access.AccessFailure;
import business.domain.account.UserAccount;
import business.domain.account.UserRole;
import business.interfaces.access.AccountRepository;
import data.jpa.entity.UserAccountEntity;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/** JPA account persistence operations scoped to the transaction's EntityManager. */
public final class JpaAccountRepository implements AccountRepository {
  private final EntityManager entityManager;

  public JpaAccountRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public Optional<LoginCredential> findForAuthentication(String normalizedEmail) {
    Objects.requireNonNull(normalizedEmail, "normalizedEmail");
    return entityManager
        .createQuery(
            "select account from UserAccountEntity account "
                + "where account.emailNormalized = :email",
            UserAccountEntity.class)
        .setParameter("email", normalizedEmail)
        .getResultStream()
        .findFirst()
        .map(
            account ->
                new LoginCredential(
                    requiredId(account.getAccountId()),
                    account.getRole(),
                    account.getAccountStatus(),
                    account.getPasswordVerifier()));
  }

  @Override
  public Optional<UserAccount> findById(long accountId) {
    return Optional.ofNullable(entityManager.find(UserAccountEntity.class, accountId))
        .map(AccessMapper::userAccount);
  }

  @Override
  public List<UserAccount> list() {
    return entityManager
        .createQuery(
            "select account from UserAccountEntity account order by account.accountId",
            UserAccountEntity.class)
        .getResultList()
        .stream()
        .map(AccessMapper::userAccount)
        .toList();
  }

  @Override
  public UserAccount insertCustomer(String normalizedEmail, String encodedVerifier, Instant now) {
    Objects.requireNonNull(normalizedEmail, "normalizedEmail");
    Objects.requireNonNull(encodedVerifier, "encodedVerifier");
    Objects.requireNonNull(now, "now");
    if (!normalizedEmail.equals(normalizedEmail.strip().toLowerCase(Locale.ROOT))) {
      throw new AccessFailure(
          AccessFailure.Code.VALIDATION, "email", "Login email must be normalized before storage.");
    }
    UserAccountEntity account =
        new UserAccountEntity(normalizedEmail, encodedVerifier, UserRole.CUSTOMER, now);
    try {
      entityManager.persist(account);
      entityManager.flush();
    } catch (RuntimeException failure) {
      if (isEmailUniqueViolation(failure)) {
        throw new AccessFailure(
            AccessFailure.Code.DUPLICATE_EMAIL,
            "email",
            "An account with this email already exists.");
      }
      throw failure;
    }
    return AccessMapper.userAccount(account);
  }

  @Override
  public UserAccount promote(long accountId, long expectedVersion, UserRole targetRole) {
    Objects.requireNonNull(targetRole, "targetRole");
    UserAccountEntity account = entityManager.find(UserAccountEntity.class, accountId);
    if (account == null) {
      throw missingAccount();
    }
    if (account.getVersion() == null || account.getVersion() != expectedVersion) {
      throw new AccessFailure(
          AccessFailure.Code.STALE_EDIT, null, "The account changed. Refresh and try again.");
    }
    account.setRole(targetRole);
    entityManager.flush();
    return AccessMapper.userAccount(account);
  }

  private static boolean isEmailUniqueViolation(Throwable failure) {
    String target = "user_account.email_normalized";
    for (Throwable current = failure; current != null; current = current.getCause()) {
      if (current instanceof SQLException sqlException) {
        String message = sqlException.getMessage();
        if ((sqlException.getErrorCode() & 0xff) == 19
            && message != null
            && message.toUpperCase(Locale.ROOT).contains("SQLITE_CONSTRAINT_UNIQUE")
            && message.toLowerCase(Locale.ROOT).contains(target)) {
          return true;
        }
      }
    }
    return false;
  }

  private static long requiredId(Long id) {
    if (id == null || id <= 0) {
      throw missingAccount();
    }
    return id;
  }

  private static AccessFailure missingAccount() {
    return new AccessFailure(
        AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE, null, "The account is unavailable.");
  }
}
