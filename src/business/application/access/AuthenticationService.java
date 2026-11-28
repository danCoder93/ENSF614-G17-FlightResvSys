package business.application.access;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.AccountStatus;
import business.domain.account.EmailPolicy;
import business.domain.account.UserRole;
import business.domain.customer.CustomerProfile;
import business.domain.customer.ProfileStatus;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.access.AccountRepository.LoginCredential;
import business.interfaces.access.PasswordService;
import business.interfaces.persistence.TransactionBoundary;
import java.util.Objects;
import java.util.Optional;

/** Account lookup and password verification without retaining credentials in session state. */
public final class AuthenticationService {
  private static final String INVALID_CREDENTIALS = "Email or password is incorrect.";

  private final TransactionBoundary<AccessRepositoryScope> transactions;
  private final PasswordService passwords;
  private final SessionManager session;

  public AuthenticationService(
      TransactionBoundary<AccessRepositoryScope> transactions,
      PasswordService passwords,
      SessionManager session) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.passwords = Objects.requireNonNull(passwords, "passwords");
    this.session = Objects.requireNonNull(session, "session");
  }

  public long beginLoginAttempt() {
    return session.beginLoginAttempt();
  }

  public AuthenticatedPrincipal login(long attemptGeneration, String email, char[] password) {
    requireCurrentAttempt(attemptGeneration);
    final String normalizedEmail;
    try {
      normalizedEmail = EmailPolicy.normalizeLogin(email);
    } catch (AccessFailure failure) {
      requireCurrentAttempt(attemptGeneration);
      throw invalidCredentials();
    }

    Optional<LoginState> state =
        transactions.execute(scope -> loadLoginState(scope, normalizedEmail));
    if (state.isEmpty() || !state.orElseThrow().enabled()) {
      performDummyVerification(attemptGeneration, password);
      requireCurrentAttempt(attemptGeneration);
      throw invalidCredentials();
    }

    LoginState loginState = state.orElseThrow();
    final boolean verified;
    try {
      verified = passwords.verify(password, loginState.credential().encodedVerifier());
    } catch (AccessFailure failure) {
      if (failure.code() == AccessFailure.Code.VALIDATION) {
        requireCurrentAttempt(attemptGeneration);
        throw invalidCredentials();
      }
      throw failure;
    }
    requireCurrentAttempt(attemptGeneration);
    if (!verified) {
      throw invalidCredentials();
    }

    AuthenticatedPrincipal authenticated =
        new AuthenticatedPrincipal(
            loginState.credential().accountId(), loginState.credential().role());
    if (!session.establishIfCurrent(attemptGeneration, authenticated)) {
      throw staleSession();
    }
    return authenticated;
  }

  public void logout() {
    session.clear();
  }

  private static Optional<LoginState> loadLoginState(
      AccessRepositoryScope scope, String normalizedEmail) {
    Optional<LoginCredential> found = scope.accounts().findForAuthentication(normalizedEmail);
    if (found.isEmpty()) {
      return Optional.empty();
    }
    LoginCredential credential = found.orElseThrow();
    if (credential.accountId() <= 0
        || credential.role() == null
        || credential.accountStatus() == null) {
      throw accountDataUnavailable();
    }
    if (credential.accountStatus() == AccountStatus.DISABLED) {
      return Optional.of(new LoginState(credential, false));
    }
    if (credential.accountStatus() != AccountStatus.ACTIVE) {
      throw accountDataUnavailable();
    }

    CustomerProfile customer =
        scope
            .customers()
            .findByAccountId(credential.accountId())
            .orElseThrow(AuthenticationService::accountDataUnavailable);
    if (customer.profileStatus() != ProfileStatus.ACTIVE) {
      throw accountDataUnavailable();
    }
    if (isStaff(credential.role())
        && scope.staff().findByAccountId(credential.accountId()).isEmpty()) {
      throw accountDataUnavailable();
    }
    if (credential.role() != UserRole.CUSTOMER && !isStaff(credential.role())) {
      throw accountDataUnavailable();
    }
    return Optional.of(new LoginState(credential, true));
  }

  private void performDummyVerification(long attemptGeneration, char[] password) {
    try {
      passwords.performDummyVerification(password);
    } catch (AccessFailure failure) {
      if (failure.code() == AccessFailure.Code.VALIDATION) {
        requireCurrentAttempt(attemptGeneration);
        throw invalidCredentials();
      }
      throw failure;
    }
  }

  private void requireCurrentAttempt(long attemptGeneration) {
    if (session.generation() != attemptGeneration || session.principal().isPresent()) {
      throw staleSession();
    }
  }

  private static boolean isStaff(UserRole role) {
    return role == UserRole.FLIGHT_AGENT || role == UserRole.SYSTEM_ADMINISTRATOR;
  }

  private static AccessFailure invalidCredentials() {
    return new AccessFailure(AccessFailure.Code.INVALID_CREDENTIALS, null, INVALID_CREDENTIALS);
  }

  private static AccessFailure accountDataUnavailable() {
    return new AccessFailure(
        AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
        null,
        "The account data required to sign in is unavailable.");
  }

  private static AccessFailure staleSession() {
    return new AccessFailure(
        AccessFailure.Code.STALE_SESSION, null, "The sign-in attempt is no longer current.");
  }

  private record LoginState(LoginCredential credential, boolean enabled) {}
}
