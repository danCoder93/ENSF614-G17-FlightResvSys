package presentation.access;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import business.interfaces.persistence.PersistenceFailure;
import business.interfaces.persistence.PersistenceFailureKind;
import org.junit.jupiter.api.Test;

class AccessErrorMessagesTest {
  @Test
  void preservesOnlySafeBusinessMessagesAndHidesCredentialDetails() {
    assertTrue(
        AccessErrorMessages.forFailure(
                new AccessFailure(
                    AccessFailure.Code.INVALID_CREDENTIALS,
                    null,
                    "Email or password is incorrect."))
            .contains("Email or password"));
    String message =
        AccessErrorMessages.forFailure(
            new AccessFailure(
                AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE, null, "private verifier content"));
    assertFalse(message.contains("private verifier content"));
    assertFalse(
        AccessErrorMessages.forFailure(new RuntimeException("SELECT * FROM user_account"))
            .contains("SELECT"));
  }

  @Test
  void mapsPersistenceAndStartupFailuresToSafeActionableMessages() {
    String busy =
        AccessErrorMessages.forFailure(
            new PersistenceFailure(
                PersistenceFailureKind.RESOURCE_BUSY, new RuntimeException("db path")));
    assertTrue(busy.toLowerCase(java.util.Locale.ROOT).contains("busy"));
    assertFalse(
        AccessErrorMessages.startupFailure(new RuntimeException("secret database location"))
            .contains("secret database"));
  }
}
