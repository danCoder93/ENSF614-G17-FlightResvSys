package business.domain.payment;

import business.domain.access.AccessFailure;
import business.domain.validation.TextPolicy;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Card data typed into the simulated payment form. It is validated for shape only and is never
 * persisted or logged; only the payment outcome is stored.
 */
public record CardDetails(String holderName, String number, YearMonth expiry, String securityCode) {
  public static final int MAX_HOLDER_NAME_LENGTH = 100;

  public CardDetails {
    holderName = holderName == null ? "" : holderName.strip();
    if (holderName.isEmpty()
        || holderName.length() > MAX_HOLDER_NAME_LENGTH
        || !TextPolicy.isWellFormed(holderName)) {
      throw invalid("holderName", "Enter the cardholder name.");
    }
    number = number == null ? "" : number.replaceAll("[ -]", "");
    if (!number.matches("[0-9]{12,19}") || !passesLuhn(number)) {
      throw invalid("number", "Enter a valid card number.");
    }
    Objects.requireNonNull(expiry, "expiry");
    securityCode = securityCode == null ? "" : securityCode.strip();
    if (!securityCode.matches("[0-9]{3,4}")) {
      throw invalid("securityCode", "Enter the 3 or 4 digit security code.");
    }
  }

  public String lastFour() {
    return number.substring(number.length() - 4);
  }

  public boolean isExpiredAt(YearMonth current) {
    return expiry.isBefore(Objects.requireNonNull(current, "current"));
  }

  /** Never exposes the card number or security code. */
  @Override
  public String toString() {
    return "CardDetails[ending " + lastFour() + "]";
  }

  static boolean passesLuhn(String digits) {
    int sum = 0;
    boolean doubleIt = false;
    for (int i = digits.length() - 1; i >= 0; i--) {
      int digit = digits.charAt(i) - '0';
      if (doubleIt) {
        digit *= 2;
        if (digit > 9) digit -= 9;
      }
      sum += digit;
      doubleIt = !doubleIt;
    }
    return sum % 10 == 0;
  }

  private static AccessFailure invalid(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }
}
