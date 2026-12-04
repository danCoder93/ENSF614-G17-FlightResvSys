package business.domain.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class CardDetailsTest {
  private static final YearMonth EXPIRY = YearMonth.of(2030, 6);

  @Test
  void acceptsSpacedNumberAndNeverPrintsSecrets() {
    var card = new CardDetails("  Avery Morgan ", "4242 4242-4242 4242", EXPIRY, "123");
    assertEquals("Avery Morgan", card.holderName());
    assertEquals("4242424242424242", card.number());
    assertEquals("4242", card.lastFour());
    assertFalse(card.toString().contains("424242424242"));
    assertFalse(card.toString().contains("123"));
  }

  @Test
  void rejectsMalformedInput() {
    assertField("number", () -> new CardDetails("A", "4242424242424241", EXPIRY, "123"));
    assertField("number", () -> new CardDetails("A", "4242", EXPIRY, "123"));
    assertField("number", () -> new CardDetails("A", null, EXPIRY, "123"));
    assertField("holderName", () -> new CardDetails("  ", "4242424242424242", EXPIRY, "123"));
    assertField("holderName", () -> new CardDetails(null, "4242424242424242", EXPIRY, "123"));
    assertField("securityCode", () -> new CardDetails("A", "4242424242424242", EXPIRY, "12"));
    assertField("securityCode", () -> new CardDetails("A", "4242424242424242", EXPIRY, "12a"));
  }

  @Test
  void expiryIsValidThroughTheEndOfItsMonth() {
    var card = new CardDetails("A", "4242424242424242", YearMonth.of(2026, 12), "123");
    assertFalse(card.isExpiredAt(YearMonth.of(2026, 12)));
    assertTrue(card.isExpiredAt(YearMonth.of(2027, 1)));
  }

  private static void assertField(String field, Runnable action) {
    var failure = assertThrows(AccessFailure.class, action::run);
    assertEquals(AccessFailure.Code.VALIDATION, failure.code());
    assertEquals(field, failure.field());
  }
}
