package business.domain.promotion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class PromotionDeliveryTest {
  @Test
  void rejectsInvalidIdsAndMissingDisplayFacts() {
    Instant displayedAt = Instant.parse("2026-12-01T07:00:00Z");

    assertThrows(
        IllegalArgumentException.class,
        () -> new PromotionDelivery(0, 3, YearMonth.of(2026, 12), 1, displayedAt));
    assertThrows(
        IllegalArgumentException.class,
        () -> new PromotionDelivery(2, 0, YearMonth.of(2026, 12), 1, displayedAt));
    assertThrows(
        IllegalArgumentException.class,
        () -> new PromotionDelivery(2, 3, YearMonth.of(2026, 12), 0, displayedAt));
    assertThrows(
        NullPointerException.class, () -> new PromotionDelivery(2, 3, null, 1, displayedAt));
    assertThrows(
        NullPointerException.class,
        () -> new PromotionDelivery(2, 3, YearMonth.of(2026, 12), 1, null));
  }

  @Test
  void preservesOriginalCustomerMonthGenerationAndDisplayTime() {
    Instant displayedAt = Instant.parse("2026-12-01T07:00:00Z");
    PromotionDelivery delivery =
        new PromotionDelivery(2, 3, YearMonth.of(2026, 12), 9, displayedAt);

    assertEquals(2, delivery.accountId());
    assertEquals(3, delivery.customerId());
    assertEquals(YearMonth.of(2026, 12), delivery.month());
    assertEquals(9, delivery.sessionGeneration());
    assertEquals(displayedAt, delivery.displayedAtUtc());
  }
}
