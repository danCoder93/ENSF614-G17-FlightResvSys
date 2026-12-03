package business.domain.flight;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.Currency;
import java.util.List;
import java.util.Objects;

// Strategy Pattern - Concrete Strategy
/** Sorts flights by lowest fare amount, normalizing currency minor units. */
public final class PriceSortStrategy implements FlightSortStrategy {
  private static final Comparator<FlightSummary> BY_PRICE =
      Comparator.comparing(PriceSortStrategy::majorFareAmount)
          .thenComparing(FlightSummary::fareCurrency)
          .thenComparing(FlightSummary::departureAtUtc)
          .thenComparing(FlightSummary::flightNumber)
          .thenComparingLong(FlightSummary::flightId);

  @Override
  public List<FlightSummary> sort(List<FlightSummary> flights) {
    Objects.requireNonNull(flights, "flights");
    return flights.stream().sorted(BY_PRICE).toList();
  }

  private static BigDecimal majorFareAmount(FlightSummary flight) {
    int fractionDigits;
    try {
      fractionDigits =
          Math.max(0, Currency.getInstance(flight.fareCurrency()).getDefaultFractionDigits());
    } catch (IllegalArgumentException ignored) {
      fractionDigits = 2;
    }
    return BigDecimal.valueOf(flight.fareMinor(), fractionDigits);
  }
}
