package business.domain.flight;

import java.util.List;

// Strategy Pattern - Strategy interface
/** Strategy contract for ordering flight search results. */
public interface FlightSortStrategy {
  List<FlightSummary> sort(List<FlightSummary> flights);
}
