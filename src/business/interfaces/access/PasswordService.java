package business.interfaces.access;

/** Password encoding and verification operations; submitted arrays remain caller-owned. */
public interface PasswordService {
  String encode(char[] password);

  boolean verify(char[] password, String encodedVerifier);

  void performDummyVerification(char[] password);
}
