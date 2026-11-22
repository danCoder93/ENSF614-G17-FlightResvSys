package business.domain.access;

import java.util.Objects;

/** A safe, user-facing failure from an access or account operation. */
public final class AccessFailure extends RuntimeException {
  private final Code code;
  private final String field;

  public AccessFailure(Code code, String field, String message) {
    super(Objects.requireNonNull(message, "message"));
    this.code = Objects.requireNonNull(code, "code");
    this.field = field;
  }

  public Code code() {
    return code;
  }

  public String field() {
    return field;
  }

  public enum Code {
    VALIDATION,
    INVALID_CREDENTIALS,
    DUPLICATE_EMAIL,
    FORBIDDEN,
    STALE_EDIT,
    ACCOUNT_DATA_UNAVAILABLE,
    STALE_SESSION
  }
}
