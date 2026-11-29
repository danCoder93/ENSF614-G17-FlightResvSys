package business.domain.promotion;

import business.domain.validation.TextPolicy;
import java.time.LocalDate;

/** Immutable customer-facing promotion content */
public record Promotion(
    long promotionId,
    String title,
    String message,
    LocalDate activeFrom,
    LocalDate activeUntil,
    boolean active,
    String couponCode,
    Integer discountPercent,
    String destinationAirportCode) {
  public Promotion(
      long promotionId,
      String title,
      String message,
      LocalDate activeFrom,
      LocalDate activeUntil,
      boolean active) {
    this(promotionId, title, message, activeFrom, activeUntil, active, null, null, null);
  }

  public Promotion {
    if (promotionId <= 0) {
      throw new IllegalArgumentException("promotionId must be positive");
    }
    title = requiredText(title, "title", 200);
    message = requiredText(message, "message", 4000);
    if (activeFrom != null && activeUntil != null && activeUntil.isBefore(activeFrom)) {
      throw new IllegalArgumentException("activeUntil must not precede activeFrom");
    }
    boolean hasCoupon = couponCode != null;
    boolean hasDiscount = discountPercent != null;
    boolean hasDestination = destinationAirportCode != null;
    if (hasCoupon != hasDiscount || hasCoupon != hasDestination) {
      throw new IllegalArgumentException(
          "couponCode, discountPercent, and destinationAirportCode must be supplied together");
    }
    if (hasCoupon) {
      if (!couponCode.matches("[A-Z0-9]{3,24}")) {
        throw new IllegalArgumentException(
            "couponCode must be 3 to 24 uppercase letters or digits");
      }
      if (discountPercent < 1 || discountPercent > 100) {
        throw new IllegalArgumentException("discountPercent must be between 1 and 100");
      }
      if (!destinationAirportCode.matches("[A-Z]{3}")) {
        throw new IllegalArgumentException("destinationAirportCode must be a three-letter code");
      }
    }
  }

  private static String requiredText(String value, String field, int maximumCodePoints) {
    if (value == null) {
      throw new IllegalArgumentException(field + " is required");
    }
    String normalized = value.strip();
    int length = normalized.codePointCount(0, normalized.length());
    if (!TextPolicy.isWellFormed(normalized) || length < 1 || length > maximumCodePoints) {
      throw new IllegalArgumentException(
          field + " must contain between 1 and " + maximumCodePoints + " Unicode characters");
    }
    return normalized;
  }
}
