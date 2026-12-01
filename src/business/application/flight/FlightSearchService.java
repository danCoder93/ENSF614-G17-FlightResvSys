package business.application.flight;

import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.access.Permission;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import business.interfaces.access.CurrentSession;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import java.util.List;
import java.util.Objects;

//Adapter Pattern: Client 
/** Coordinates authorized flight viewing and search use cases. */
public final class FlightSearchService {
  private final TransactionBoundary<FlightRepositoryScope> transactions;
  private final CurrentSession session;
  private final AuthorizationPolicy authorization;

  public FlightSearchService(
      TransactionBoundary<FlightRepositoryScope> transactions,
      CurrentSession session,
      AuthorizationPolicy authorization) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.session = Objects.requireNonNull(session, "session");
    this.authorization = Objects.requireNonNull(authorization, "authorization");
  }

  public List<FlightSummary> listScheduledFlights() {
    return searchFlights(FlightSearchCriteria.empty());
  }

  public List<FlightSummary> searchFlights(FlightSearchCriteria criteria) {
    Objects.requireNonNull(criteria, "criteria");
    AuthenticatedPrincipal principal = session.requirePrincipal();
    authorization.require(principal, Permission.SEARCH_FLIGHTS);
    return List.copyOf(
        transactions.execute(scope -> scope.flights().searchScheduledFlights(criteria)));
  }
}
