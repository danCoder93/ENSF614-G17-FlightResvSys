package business.domain.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class FlightSearchCriteriaTest {
  @Test
  void normalizesBlankFieldsToNullAndTracksEmptyState() {
    FlightSearchCriteria empty = FlightSearchCriteria.parse("  ", null, " ", "\t");

    assertTrue(empty.isEmpty());
    assertNull(empty.origin());
    assertNull(empty.destination());
    assertNull(empty.departureDate());
    assertNull(empty.airline());
    assertEquals(FlightSearchCriteria.empty(), empty);
  }

  @Test
  void parsesValidFiltersAndTrimsText() {
    FlightSearchCriteria criteria =
        FlightSearchCriteria.parse(" YVR ", " YYZ ", " 2026-12-15 ", " Air Canada ");

    assertFalse(criteria.isEmpty());
    assertEquals("YVR", criteria.origin());
    assertEquals("YYZ", criteria.destination());
    assertEquals(LocalDate.of(2026, 12, 15), criteria.departureDate());
    assertEquals("Air Canada", criteria.airline());
  }

  @Test
  void rejectsInvalidDateFormatAndMalformedText() {
    IllegalArgumentException badDate =
        assertThrows(
            IllegalArgumentException.class,
            () -> FlightSearchCriteria.parse("YVR", null, "12/15/2026", null));
    assertTrue(badDate.getMessage().contains("YYYY-MM-DD"));

    assertThrows(
        IllegalArgumentException.class,
        () -> FlightSearchCriteria.parse("bad\u0000origin", null, null, null));
    assertThrows(
        IllegalArgumentException.class,
        () -> FlightSearchCriteria.parse("a".repeat(121), null, null, null));
  }
}
