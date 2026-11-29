package business.domain.promotion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PromotionTest {
  @Test
  void rejectsInvalidIdentityContentAndDateWindow() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new Promotion(0, "Title", "Message", null, null, true));
    assertThrows(
        IllegalArgumentException.class, () -> new Promotion(1, "  ", "Message", null, null, true));
    assertThrows(
        IllegalArgumentException.class, () -> new Promotion(1, "Title", "  ", null, null, true));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new Promotion(
                1,
                "Title",
                "Message",
                LocalDate.parse("2026-12-02"),
                LocalDate.parse("2026-12-01"),
                true));
  }

  @Test
  void preservesValidatedContentAndOptionalDates() {
    LocalDate start = LocalDate.parse("2026-12-01");
    LocalDate end = LocalDate.parse("2026-12-31");
    Promotion promotion = new Promotion(7, "Winter", "Save on travel", start, end, true);

    assertEquals(7, promotion.promotionId());
    assertEquals("Winter", promotion.title());
    assertEquals("Save on travel", promotion.message());
    assertEquals(start, promotion.activeFrom());
    assertEquals(end, promotion.activeUntil());
  }
}
