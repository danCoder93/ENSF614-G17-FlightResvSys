package business.domain.account;

import business.domain.access.AccessFailure;
import business.domain.validation.TextPolicy;

/** Project-scoped email validation and canonicalization for account and contact fields. */
public final class EmailPolicy {
  private EmailPolicy() {}

  public static String normalizeLogin(String email) {
    String canonical = validate(email, "email").toLowerCase(java.util.Locale.ROOT);
    return validate(canonical, "email");
  }

  public static String contactEmail(String email) {
    return validate(email, "contactEmail");
  }

  private static String validate(String email, String field) {
    if (email == null) {
      throw invalid(field);
    }
    String value = email.strip();
    if (value.isEmpty()
        || value.codePointCount(0, value.length()) > 254
        || !TextPolicy.isWellFormed(value)) {
      throw invalid(field);
    }

    int at = value.indexOf('@');
    if (at <= 0 || at != value.lastIndexOf('@') || at == value.length() - 1) {
      throw invalid(field);
    }
    String local = value.substring(0, at);
    String domain = value.substring(at + 1);
    if (local.isBlank() || hasWhitespaceOrControl(local) || hasWhitespaceOrControl(domain)) {
      throw invalid(field);
    }

    String[] labels = domain.split("\\.", -1);
    if (labels.length < 2) {
      throw invalid(field);
    }
    for (String label : labels) {
      if (label.isEmpty() || label.startsWith("-") || label.endsWith("-")) {
        throw invalid(field);
      }
      for (int i = 0; i < label.length(); ) {
        int codePoint = label.codePointAt(i);
        if (!(Character.isLetterOrDigit(codePoint) || codePoint == '-')) {
          throw invalid(field);
        }
        i += Character.charCount(codePoint);
      }
    }
    return value;
  }

  private static boolean hasWhitespaceOrControl(String value) {
    for (int i = 0; i < value.length(); ) {
      int codePoint = value.codePointAt(i);
      if (Character.isWhitespace(codePoint) || Character.isISOControl(codePoint)) {
        return true;
      }
      i += Character.charCount(codePoint);
    }
    return false;
  }

  private static AccessFailure invalid(String field) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, "Enter a valid email address.");
  }
}
