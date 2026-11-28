package business.domain.customer;

import business.domain.access.AccessFailure;
import business.domain.account.EmailPolicy;
import business.domain.validation.TextPolicy;

/** The personal fields customers may update without changing authentication identity. */
public record PersonalDetails(
    String firstName, String lastName, String contactEmail, String phone) {
  public PersonalDetails {
    firstName = requiredName(firstName, "firstName");
    lastName = requiredName(lastName, "lastName");
    contactEmail = EmailPolicy.contactEmail(contactEmail);
    phone = optionalPhone(phone);
  }

  private static String requiredName(String value, String field) {
    if (value == null) {
      throw invalid(field, "Enter a name between 1 and 100 characters.");
    }
    String normalized = value.strip();
    if (!TextPolicy.isWellFormed(normalized)
        || normalized.codePointCount(0, normalized.length()) < 1
        || normalized.codePointCount(0, normalized.length()) > 100) {
      throw invalid(field, "Enter a name between 1 and 100 characters.");
    }
    return normalized;
  }

  private static String optionalPhone(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    String normalized = value.strip();
    if (!TextPolicy.isWellFormed(normalized)
        || normalized.codePointCount(0, normalized.length()) > 40) {
      throw invalid("phone", "Enter a phone number of at most 40 characters.");
    }
    for (int i = 0; i < normalized.length(); ) {
      int codePoint = normalized.codePointAt(i);
      if (!(codePoint >= '0' && codePoint <= '9')
          && codePoint != '+'
          && codePoint != '('
          && codePoint != ')'
          && codePoint != '-'
          && codePoint != '.'
          && codePoint != ' ') {
        throw invalid("phone", "Enter a phone number using familiar punctuation.");
      }
      i += Character.charCount(codePoint);
    }
    return normalized;
  }

  private static AccessFailure invalid(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }
}
