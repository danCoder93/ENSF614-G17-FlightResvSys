package data.security;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class Pbkdf2PasswordServiceTest {
  private final Pbkdf2PasswordService service = new Pbkdf2PasswordService();

  @Test
  void verifiesTheExistingSeededAgentCredentialAndRejectsAnotherPassword() {
    String verifier =
        "pbkdf2-sha256$600000$SODtewgvYQhz7ve24UpAyg$A3ek6cBaywcDMJ7VvuZcvkXaT6N2LqWp8bjMvzd0ScE";

    assertTrue(service.verify("Demo-Agent-2026!".toCharArray(), verifier));
    assertFalse(service.verify("Wrong-Agent-2026!".toCharArray(), verifier));
  }

  @Test
  void encodesRoundTripsExactUnicodeAndDoesNotMutateCallerBuffer() {
    char[] password = "  long passphrase 🛫 with spaces  ".toCharArray();
    char[] original = password.clone();

    String first = service.encode(password);
    String second = service.encode(password);

    assertArrayEquals(original, password);
    assertNotEquals(first.split("\\$")[2], second.split("\\$")[2]);
    assertTrue(service.verify(original, first));
    assertFalse(service.verify("long passphrase 🛫 with spaces".toCharArray(), first));
  }

  @Test
  void existingSupportedShortPasswordRemainsVerifiable() {
    String verifier = service.encode("x".toCharArray());

    assertTrue(service.verify("x".toCharArray(), verifier));
  }

  @Test
  void rejectsMalformedOrUnsupportedStoredVerifiersBeforeDerivation() {
    String salt = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[16]);
    String key = Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
    String password = "a submitted secret";

    for (String verifier :
        new String[] {
          "",
          "plain$" + password,
          "pbkdf2-sha512$600000$" + salt + "$" + key,
          "pbkdf2-sha256$0$" + salt + "$" + key,
          "pbkdf2-sha256$-1$" + salt + "$" + key,
          "pbkdf2-sha256$1$" + salt + "$" + key,
          "pbkdf2-sha256$600001$" + salt + "$" + key,
          "pbkdf2-sha256$999999999999999999999$" + salt + "$" + key,
          "pbkdf2-sha256$600000$" + salt + "=$" + key,
          "pbkdf2-sha256$600000$" + salt.substring(1) + "$" + key,
          "pbkdf2-sha256$600000$" + salt + "$" + key + "=",
          "pbkdf2-sha256$600000$" + salt + "$" + key.substring(1)
        }) {
      AccessFailure failure =
          assertThrows(
              AccessFailure.class,
              () -> service.verify(password.toCharArray(), verifier),
              verifier);
      assertEquals(AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE, failure.code());
      assertFalse(failure.getMessage().contains(password));
      if (!verifier.isEmpty()) {
        assertFalse(failure.getMessage().contains(verifier));
      }
    }
  }

  @Test
  void rejectsInvalidPasswordUtf16AndPreservesDistinctUnicodeNormalizationForms() {
    assertThrows(AccessFailure.class, () -> service.encode(new char[] {'x', '\uD800'}));
    assertThrows(
        AccessFailure.class,
        () -> service.verify(new char[129], service.encode("x".toCharArray())));

    char[] composed = "é".toCharArray();
    char[] decomposed = "e\u0301".toCharArray();
    String verifier = service.encode(composed);
    assertFalse(service.verify(decomposed, verifier));
  }

  @Test
  void runsOneBoundedDummyDerivationWithoutReturningAnIdentity() {
    assertDoesNotThrow(() -> service.performDummyVerification("submitted value".toCharArray()));
  }

  @Test
  void matchesTheRfc7914Pbkdf2HmacSha256ReferenceVector() {
    byte[] derived =
        Pbkdf2PasswordService.derive(
            "passwd".toCharArray(), "salt".getBytes(StandardCharsets.US_ASCII), 1, 64);

    assertEqualsHex(
        "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc"
            + "49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
        derived);
  }

  private static void assertEqualsHex(String expected, byte[] actual) {
    StringBuilder encoded = new StringBuilder();
    for (byte value : actual) {
      encoded.append(String.format("%02x", value & 0xff));
    }
    assertTrue(expected.contentEquals(encoded));
  }
}
