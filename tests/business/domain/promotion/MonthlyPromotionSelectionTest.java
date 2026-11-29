package business.domain.promotion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class MonthlyPromotionSelectionTest {
  @Test
  void requiresMonthPromotionAndSelectionTime() {
    Promotion promotion = new Promotion(1, "Winter", "A monthly offer", null, null, true);
    Instant selectedAt = Instant.parse("2026-12-01T07:00:00Z");

    assertThrows(
        NullPointerException.class,
        () -> new MonthlyPromotionSelection(null, promotion, selectedAt));
    assertThrows(
        NullPointerException.class,
        () -> new MonthlyPromotionSelection(YearMonth.of(2026, 12), null, selectedAt));
    assertThrows(
        NullPointerException.class,
        () -> new MonthlyPromotionSelection(YearMonth.of(2026, 12), promotion, null));
  }

  @Test
  void retainsTheCalendarMonthAndUtcSelectionInstant() {
    YearMonth month = YearMonth.of(2026, 12);
    Promotion promotion = new Promotion(1, "Winter", "A monthly offer", null, null, true);
    Instant selectedAt = Instant.parse("2026-12-01T07:00:00Z");
    MonthlyPromotionSelection selection =
        new MonthlyPromotionSelection(month, promotion, selectedAt);

    assertEquals(month, selection.month());
    assertEquals(promotion, selection.promotion());
    assertEquals(selectedAt, selection.selectedAtUtc());
  }
}
