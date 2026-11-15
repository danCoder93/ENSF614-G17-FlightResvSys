package business.interfaces.persistence;

import java.util.Objects;

/** A persistence failure translated without exposing a database or ORM exception type. */
public final class PersistenceFailure extends RuntimeException {
  private final PersistenceFailureKind kind;

  public PersistenceFailure(PersistenceFailureKind kind, Throwable cause) {
    super("Persistence operation failed: " + Objects.requireNonNull(kind, "kind"), cause);
    this.kind = kind;
  }

  public PersistenceFailureKind getKind() {
    return kind;
  }
}
