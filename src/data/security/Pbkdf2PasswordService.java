package data.security;

import business.domain.access.AccessFailure;
import business.interfaces.access.PasswordService;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** PBKDF2-HMAC-SHA256 adapter compatible with the application's V2 credentials. */
public final class Pbkdf2PasswordService implements PasswordService {
  private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
  private static final String FORMAT_PREFIX = "pbkdf2-sha256";
  private static final int ITERATIONS = 600_000;
  private static final int SALT_BYTES = 16;
  private static final int KEY_BYTES = 32;
  private static final int MAX_PASSWORD_CODE_POINTS = 128;
  private static final int MAX_VERIFIER_LENGTH = 128;
  private static final byte[] DUMMY_SALT = new byte[SALT_BYTES];

  private final SecureRandom secureRandom;

  public Pbkdf2PasswordService() {
    this(new SecureRandom());
  }

  Pbkdf2PasswordService(SecureRandom secureRandom) {
    this.secureRandom = java.util.Objects.requireNonNull(secureRandom, "secureRandom");
  }

  @Override
  public String encode(char[] password) {
    char[] passwordCopy = validatedCopy(password);
    byte[] salt = new byte[SALT_BYTES];
    byte[] derivedKey = null;
    try {
      secureRandom.nextBytes(salt);
      derivedKey = derive(passwordCopy, salt, ITERATIONS, KEY_BYTES);
      Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
      return FORMAT_PREFIX
          + "$"
          + ITERATIONS
          + "$"
          + encoder.encodeToString(salt)
          + "$"
          + encoder.encodeToString(derivedKey);
    } finally {
      Arrays.fill(passwordCopy, '\0');
      Arrays.fill(salt, (byte) 0);
      if (derivedKey != null) {
        Arrays.fill(derivedKey, (byte) 0);
      }
    }
  }

  @Override
  public boolean verify(char[] password, String encodedVerifier) {
    char[] passwordCopy = validatedCopy(password);
    ParsedVerifier parsed = null;
    byte[] actual = null;
    try {
      parsed = parse(encodedVerifier);
      actual = derive(passwordCopy, parsed.salt(), ITERATIONS, KEY_BYTES);
      return MessageDigest.isEqual(parsed.derivedKey(), actual);
    } finally {
      Arrays.fill(passwordCopy, '\0');
      if (parsed != null) {
        parsed.clear();
      }
      if (actual != null) {
        Arrays.fill(actual, (byte) 0);
      }
    }
  }

  @Override
  public void performDummyVerification(char[] password) {
    char[] passwordCopy = validatedCopy(password);
    byte[] derivedKey = null;
    try {
      derivedKey = derive(passwordCopy, DUMMY_SALT, ITERATIONS, KEY_BYTES);
    } finally {
      Arrays.fill(passwordCopy, '\0');
      if (derivedKey != null) {
        Arrays.fill(derivedKey, (byte) 0);
      }
    }
  }

  static byte[] derive(char[] password, byte[] salt, int iterations, int keyBytes) {
    if (iterations < 1 || iterations > ITERATIONS || keyBytes < 1 || keyBytes > 64) {
      throw invalidCredentialData();
    }
    if (salt == null || salt.length < 1 || salt.length > 64) {
      throw invalidCredentialData();
    }
    char[] passwordCopy = password.clone();
    byte[] saltCopy = salt.clone();
    PBEKeySpec keySpec = null;
    try {
      keySpec = new PBEKeySpec(passwordCopy, saltCopy, iterations, keyBytes * Byte.SIZE);
      SecretKey key = SecretKeyFactory.getInstance(ALGORITHM).generateSecret(keySpec);
      byte[] encoded = key.getEncoded();
      if (encoded == null || encoded.length != keyBytes) {
        if (encoded != null) {
          Arrays.fill(encoded, (byte) 0);
        }
        throw invalidCredentialData();
      }
      return encoded;
    } catch (GeneralSecurityException exception) {
      throw new AccessFailure(
          AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
          null,
          "Password verification is unavailable.");
    } finally {
      Arrays.fill(passwordCopy, '\0');
      Arrays.fill(saltCopy, (byte) 0);
      if (keySpec != null) {
        keySpec.clearPassword();
      }
    }
  }

  private static char[] validatedCopy(char[] password) {
    if (password == null || !wellFormed(password)) {
      throw new AccessFailure(
          AccessFailure.Code.VALIDATION,
          "password",
          "Password must contain well-formed text of at most 128 characters.");
    }
    return password.clone();
  }

  private static boolean wellFormed(char[] value) {
    int codePoints = 0;
    for (int i = 0; i < value.length; i++) {
      char current = value[i];
      if (Character.isHighSurrogate(current)) {
        if (i + 1 >= value.length || !Character.isLowSurrogate(value[++i])) {
          return false;
        }
      } else if (Character.isLowSurrogate(current)) {
        return false;
      }
      if (++codePoints > MAX_PASSWORD_CODE_POINTS) {
        return false;
      }
    }
    return true;
  }

  private static ParsedVerifier parse(String encodedVerifier) {
    if (encodedVerifier == null || encodedVerifier.length() > MAX_VERIFIER_LENGTH) {
      throw invalidCredentialData();
    }
    String[] parts = encodedVerifier.split("\\$", -1);
    if (parts.length != 4 || !FORMAT_PREFIX.equals(parts[0])) {
      throw invalidCredentialData();
    }
    if (!Integer.toString(ITERATIONS).equals(parts[1])) {
      throw invalidCredentialData();
    }
    byte[] salt = decodeCanonical(parts[2], SALT_BYTES);
    try {
      byte[] derivedKey = decodeCanonical(parts[3], KEY_BYTES);
      return new ParsedVerifier(salt, derivedKey);
    } catch (RuntimeException exception) {
      Arrays.fill(salt, (byte) 0);
      throw exception;
    }
  }

  private static byte[] decodeCanonical(String encoded, int expectedLength) {
    try {
      byte[] decoded = Base64.getUrlDecoder().decode(encoded);
      String canonical = Base64.getUrlEncoder().withoutPadding().encodeToString(decoded);
      if (decoded.length != expectedLength || !canonical.equals(encoded)) {
        Arrays.fill(decoded, (byte) 0);
        throw invalidCredentialData();
      }
      return decoded;
    } catch (IllegalArgumentException exception) {
      throw invalidCredentialData();
    }
  }

  private static AccessFailure invalidCredentialData() {
    return new AccessFailure(
        AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
        null,
        "The stored password verifier is not supported.");
  }

  private record ParsedVerifier(byte[] salt, byte[] derivedKey) {
    private void clear() {
      Arrays.fill(salt, (byte) 0);
      Arrays.fill(derivedKey, (byte) 0);
    }
  }
}
