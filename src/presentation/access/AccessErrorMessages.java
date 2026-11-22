package presentation.access;

import business.domain.access.AccessFailure;
import business.interfaces.persistence.PersistenceFailure;

/** Converts business and storage failures into safe text suitable for Swing dialogs. */
public final class AccessErrorMessages {
  private AccessErrorMessages() {}

  public static String forFailure(Throwable failure) {
    if (failure instanceof AccessFailure accessFailure) {
      return switch (accessFailure.code()) {
        case VALIDATION -> accessFailure.getMessage();
        case INVALID_CREDENTIALS -> "Email or password is incorrect.";
        case DUPLICATE_EMAIL -> "An account with this email already exists.";
        case FORBIDDEN -> "You are not allowed to do that.";
        case STALE_EDIT -> "The information changed. Refresh and review it before saving again.";
        case ACCOUNT_DATA_UNAVAILABLE -> "Required account data is unavailable. Contact support.";
        case STALE_SESSION -> "Your sign-in changed. Please try again.";
      };
    }
    if (failure instanceof PersistenceFailure persistenceFailure) {
      return switch (persistenceFailure.getKind()) {
        case RESOURCE_BUSY -> "The local database is busy. Try again shortly.";
        case OPTIMISTIC_CONFLICT ->
            "The information changed. Refresh and review it before saving again.";
        case CONSTRAINT_VIOLATION, DATABASE_UNAVAILABLE, PERSISTENCE_FAILURE ->
            "The operation could not be saved. Try again.";
      };
    }
    return "The operation could not be completed.";
  }

  public static String startupFailure(Throwable failure) {
    return "The application could not initialize its local database.";
  }
}
