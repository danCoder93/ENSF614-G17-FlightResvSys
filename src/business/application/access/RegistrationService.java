package business.application.access;

import business.domain.access.AccessFailure;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.EmailPolicy;
import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.access.CurrentSession;
import business.interfaces.access.PasswordService;
import business.interfaces.persistence.TransactionBoundary;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

/** Shared self-service and staff-assisted creation of ordinary Customer accounts. */
public final class RegistrationService {
  private static final int MIN_PASSWORD_CODE_POINTS = 15;
  private static final int MAX_PASSWORD_CODE_POINTS = 128;

  private final TransactionBoundary<AccessRepositoryScope> transactions;
  private final PasswordService passwords;
  private final CurrentSession currentSession;
  private final AuthorizationPolicy authorization;
  private final Clock clock;

  public RegistrationService(
      TransactionBoundary<AccessRepositoryScope> transactions,
      PasswordService passwords,
      CurrentSession currentSession,
      AuthorizationPolicy authorization,
      Clock clock) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.passwords = Objects.requireNonNull(passwords, "passwords");
    this.currentSession = Objects.requireNonNull(currentSession, "currentSession");
    this.authorization = Objects.requireNonNull(authorization, "authorization");
    this.clock = Objects.requireNonNull(clock, "clock");
  }

  public Receipt register(Command command) {
    return create(command);
  }

  public Receipt registerAssisted(Command command) {
    authorization.require(
        currentSession.requirePrincipal(),
        business.domain.access.Permission.CREATE_CUSTOMER_ACCOUNT);
    return create(command);
  }

  private Receipt create(Command command) {
    Objects.requireNonNull(command, "command");
    String email = EmailPolicy.normalizeLogin(command.email());
    PersonalDetails details =
        new PersonalDetails(command.firstName(), command.lastName(), email, command.phone());
    char[] password = null;
    char[] confirmation = null;
    String encodedVerifier;
    try {
      password = command.passwordCopy();
      confirmation = command.confirmationCopy();
      validateNewPassword(password, "password");
      validateNewPassword(confirmation, "confirmation");
      if (!Arrays.equals(password, confirmation)) {
        throw validation("confirmation", "Passwords do not match.");
      }
      encodedVerifier = passwords.encode(password);
    } finally {
      clear(password);
      clear(confirmation);
    }

    Instant now = clock.instant();
    return transactions.execute(
        scope -> {
          var account = scope.accounts().insertCustomer(email, encodedVerifier, now);
          CustomerProfile profile = scope.customers().insert(account.accountId(), details, now);
          return new Receipt(account.accountId(), profile.customerId(), email);
        });
  }

  private static void validateNewPassword(char[] password, String field) {
    if (password == null) {
      throw validation(field, "Enter a password between 15 and 128 characters.");
    }
    int codePoints = 0;
    for (int i = 0; i < password.length; i++) {
      char current = password[i];
      if (Character.isHighSurrogate(current)) {
        if (i + 1 >= password.length || !Character.isLowSurrogate(password[++i])) {
          throw validation(field, "Password must contain well-formed Unicode text.");
        }
      } else if (Character.isLowSurrogate(current)) {
        throw validation(field, "Password must contain well-formed Unicode text.");
      }
      codePoints++;
      if (codePoints > MAX_PASSWORD_CODE_POINTS) {
        throw validation(field, "Enter a password between 15 and 128 characters.");
      }
    }
    if (codePoints < MIN_PASSWORD_CODE_POINTS) {
      throw validation(field, "Enter a password between 15 and 128 characters.");
    }
  }

  private static AccessFailure validation(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }

  private static void clear(char[] value) {
    if (value != null) {
      Arrays.fill(value, '\0');
    }
  }

  /** Secret-owning request snapshot. Close it when the submitting operation finishes. */
  public static final class Command implements AutoCloseable {
    private final String firstName;
    private final String lastName;
    private final String email;
    private final String phone;
    private char[] password;
    private char[] confirmation;
    private boolean closed;

    public Command(
        String firstName,
        String lastName,
        String email,
        char[] password,
        char[] confirmation,
        String phone) {
      this.firstName = firstName;
      this.lastName = lastName;
      this.email = email;
      this.password = password == null ? null : password.clone();
      this.confirmation = confirmation == null ? null : confirmation.clone();
      this.phone = phone;
    }

    public String firstName() {
      return firstName;
    }

    public String lastName() {
      return lastName;
    }

    public String email() {
      return email;
    }

    public String phone() {
      return phone;
    }

    public synchronized char[] passwordCopy() {
      ensureOpen();
      return password == null ? null : password.clone();
    }

    public synchronized char[] confirmationCopy() {
      ensureOpen();
      return confirmation == null ? null : confirmation.clone();
    }

    @Override
    public synchronized void close() {
      if (!closed) {
        clear(password);
        clear(confirmation);
        password = null;
        confirmation = null;
        closed = true;
      }
    }

    @Override
    public String toString() {
      return "RegistrationService.Command[<redacted>]";
    }

    private void ensureOpen() {
      if (closed) {
        throw new IllegalStateException("Registration command is closed.");
      }
    }
  }

  public record Receipt(long accountId, long customerId, String emailNormalized) {
    public Receipt {
      if (accountId <= 0 || customerId <= 0) {
        throw new IllegalArgumentException("accountId and customerId must be positive");
      }
      Objects.requireNonNull(emailNormalized, "emailNormalized");
    }
  }
}
