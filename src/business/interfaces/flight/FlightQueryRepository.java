package business.interfaces.flight;

import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import java.util.List;
import java.util.Optional;

// Adapter Pattern -Target
public interface FlightQueryRepository {
  List<FlightSummary> searchScheduledFlights(FlightSearchCriteria criteria);

  List<FlightDetails> searchFlightSchedules(
      FlightSearchCriteria criteria, FlightScheduleStatus statusFilter);

  Optional<FlightDetails> findFlightDetailsById(long flightId);

  default List<FlightSummary> findScheduledFlights() {
    return searchScheduledFlights(FlightSearchCriteria.empty());
  }
}
