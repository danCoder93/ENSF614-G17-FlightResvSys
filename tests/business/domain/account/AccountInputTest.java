package business.domain.account;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.domain.access.AccessFailure;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AccountInputTest {
  @Test
  void normalizesLoginEmailWithRootLocaleAndTrimsSurroundingSpace() {
    assertEquals("sam@example.test", EmailPolicy.normalizeLogin(" Sam@Example.Test "));
  }

  @Test
  void validatesTheCanonicalEmailAndRetainsSupportedUnicodeDomains() {
    assertEquals("person@éxample.test", EmailPolicy.normalizeLogin("Person@Éxample.Test"));
    assertThrows(AccessFailure.class, () -> EmailPolicy.normalizeLogin("person@İ.example"));
  }

  @Test
  void rejectsMalformedAndAmbiguousLoginEmailInputs() {
    assertThrows(AccessFailure.class, () -> EmailPolicy.normalizeLogin("sam@@example.test"));
    assertThrows(AccessFailure.class, () -> EmailPolicy.normalizeLogin("sam@localhost"));
    assertThrows(AccessFailure.class, () -> EmailPolicy.normalizeLogin("sam @example.test"));
    assertThrows(AccessFailure.class, () -> EmailPolicy.normalizeLogin("sam@exa..mple.test"));
    assertThrows(AccessFailure.class, () -> EmailPolicy.normalizeLogin("sam\u0000@example.test"));
    assertThrows(AccessFailure.class, () -> EmailPolicy.normalizeLogin("sam\uD800@example.test"));
  }

  @Test
  void employeeNumberUsesStableAsciiDigitsAndDoesNotTruncateLargeIds() {
    assertEquals("EMP-000012", EmployeeNumbers.forAccount(12));
    assertEquals("EMP-1234567", EmployeeNumbers.forAccount(1_234_567));
    assertThrows(AccessFailure.class, () -> EmployeeNumbers.forAccount(0));
  }

  @Test
  void accountSnapshotRequiresValidIdentityAndVersion() {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new UserAccount(
                0,
                "sam@example.test",
                UserRole.CUSTOMER,
                AccountStatus.ACTIVE,
                Instant.parse("2026-01-01T00:00:00Z"),
                0));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new UserAccount(
                1,
                "sam@example.test",
                UserRole.CUSTOMER,
                AccountStatus.ACTIVE,
                Instant.parse("2026-01-01T00:00:00Z"),
                -1));
  }
}
