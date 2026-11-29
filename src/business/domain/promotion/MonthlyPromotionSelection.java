package business.domain.promotion;

import java.time.Instant;
import java.time.YearMonth;
import java.util.Objects;

/** Immutable, database-wide promotion selection for one calendar month. */
public record MonthlyPromotionSelection(
    YearMonth month, Promotion promotion, Instant selectedAtUtc) {
  public MonthlyPromotionSelection {
    Objects.requireNonNull(month, "month");
    requirePersistableYear(month);
    Objects.requireNonNull(promotion, "promotion");
    Objects.requireNonNull(selectedAtUtc, "selectedAtUtc");
  }

  private static void requirePersistableYear(YearMonth month) {
    if (month.getYear() < 1 || month.getYear() > 9999) {
      throw new IllegalArgumentException("Month year must be between 0001 and 9999");
    }
  }
}
