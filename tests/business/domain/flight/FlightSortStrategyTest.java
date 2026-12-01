package business.domain.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class FlightSortStrategyTest {
  @Test
  void departureTimeSortOrdersChronologicallyWithDeterministicTieBreakers() {
    FlightSummary later = flight(1, "UA200", "2026-12-15T18:00:00Z", 15000, "USD");
    FlightSummary earlierB = flight(2, "DL200", "2026-12-15T13:00:00Z", 25000, "USD");
    FlightSummary earlierA = flight(3, "AA100", "2026-12-15T13:00:00Z", 30000, "USD");
    List<FlightSummary> input = new ArrayList<>(List.of(later, earlierB, earlierA));

    FlightSortStrategy strategy = new DepartureTimeSortStrategy();
    List<FlightSummary> sorted = strategy.sort(input);

    assertEquals(List.of(earlierA, earlierB, later), sorted);
    assertEquals(List.of(later, earlierB, earlierA), input);
    assertNotSame(input, sorted);
  }

  @Test
  void priceSortOrdersByMajorCurrencyAmountAndNormalizesDecimalScales() {
    FlightSummary expensiveUsd = flight(1, "AA1", "2026-12-15T13:00:00Z", 32900, "USD");
    FlightSummary cheapUsd = flight(2, "UA623", "2026-12-15T16:00:00Z", 13900, "USD");
    FlightSummary zeroDecimalJpy = flight(3, "NH52", "2026-12-15T00:30:00Z", 19800, "JPY");
    FlightSummary tiedCheapEarlier = flight(4, "DL100", "2026-12-15T10:00:00Z", 13900, "USD");
    List<FlightSummary> input =
        new ArrayList<>(List.of(zeroDecimalJpy, expensiveUsd, cheapUsd, tiedCheapEarlier));

    FlightSortStrategy strategy = new PriceSortStrategy();
    List<FlightSummary> sorted = strategy.sort(input);

    assertEquals(List.of(tiedCheapEarlier, cheapUsd, expensiveUsd, zeroDecimalJpy), sorted);
    assertEquals(List.of(zeroDecimalJpy, expensiveUsd, cheapUsd, tiedCheapEarlier), input);
  }

  private static FlightSummary flight(
      long id, String number, String departureUtc, long fareMinor, String currency) {
    Instant departure = Instant.parse(departureUtc);
    return new FlightSummary(
        id,
        number,
        number.substring(0, 2),
        "Airline " + number.substring(0, 2),
        "YVR",
        "Vancouver",
        ZoneId.of("America/Vancouver"),
        "YYZ",
        "Toronto",
        ZoneId.of("America/Toronto"),
        departure,
        departure.plusSeconds(7200),
        fareMinor,
        currency,
        180,
        150);
  }
}
