// Adapter Pattern -Target
package business.interfaces.flight;

import business.domain.flight.FlightSummary;
import java.util.List;


public interface FlightQueryRepository {
  List<FlightSummary> findScheduledFlights();
}
