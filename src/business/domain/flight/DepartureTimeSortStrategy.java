package business.domain.flight;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

// Strategy Pattern - Concrete Strategy
/** Sorts flights by earliest departure time, breaking ties deterministically. */
public final class DepartureTimeSortStrategy implements FlightSortStrategy {
  private static final Comparator<FlightSummary> BY_DEPARTURE_TIME =
      Comparator.comparing(FlightSummary::departureAtUtc)
          .thenComparing(FlightSummary::flightNumber)
          .thenComparingLong(FlightSummary::flightId);

  @Override
  public List<FlightSummary> sort(List<FlightSummary> flights) {
    Objects.requireNonNull(flights, "flights");
    return flights.stream().sorted(BY_DEPARTURE_TIME).toList();
  }
}
