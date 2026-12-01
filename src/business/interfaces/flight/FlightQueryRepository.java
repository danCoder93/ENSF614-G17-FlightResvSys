package business.interfaces.flight;

import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import java.util.List;

// Adapter Pattern -Target
public interface FlightQueryRepository {
  List<FlightSummary> searchScheduledFlights(FlightSearchCriteria criteria);

  default List<FlightSummary> findScheduledFlights() {
    return searchScheduledFlights(FlightSearchCriteria.empty());
  }
}
