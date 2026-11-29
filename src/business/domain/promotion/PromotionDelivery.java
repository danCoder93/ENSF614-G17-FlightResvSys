package business.domain.promotion;

import java.time.Instant;
import java.time.YearMonth;
import java.util.Objects;

/** Persistence value for an offer that became visible to one customer. */
public record PromotionDelivery(
    long accountId,
    long customerId,
    YearMonth month,
    long sessionGeneration,
    Instant displayedAtUtc) {
  public PromotionDelivery {
    if (accountId <= 0 || customerId <= 0) {
      throw new IllegalArgumentException("accountId and customerId must be positive");
    }
    if (sessionGeneration <= 0) {
      throw new IllegalArgumentException("sessionGeneration must be positive");
    }
    Objects.requireNonNull(month, "month");
    if (month.getYear() < 1 || month.getYear() > 9999) {
      throw new IllegalArgumentException("Month year must be between 0001 and 9999");
    }
    Objects.requireNonNull(displayedAtUtc, "displayedAtUtc");
  }
}
