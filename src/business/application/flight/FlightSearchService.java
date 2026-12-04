package business.application.flight;

import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.access.Permission;
import business.domain.flight.DepartureTimeSortStrategy;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSortStrategy;
import business.domain.flight.FlightSummary;
import business.interfaces.access.CurrentSession;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

// Adapter Pattern: Client | Strategy Pattern: Context
/** Coordinates authorized flight viewing and search use cases. */
public final class FlightSearchService {
  private static final FlightSortStrategy DEFAULT_SORT_STRATEGY = new DepartureTimeSortStrategy();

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
    return searchFlights(FlightSearchCriteria.empty(), DEFAULT_SORT_STRATEGY);
  }

  public List<FlightSummary> searchFlights(FlightSearchCriteria criteria) {
    return searchFlights(criteria, DEFAULT_SORT_STRATEGY);
  }

  public List<FlightSummary> searchFlights(
      FlightSearchCriteria criteria, FlightSortStrategy sortStrategy) {
    Objects.requireNonNull(criteria, "criteria");
    Objects.requireNonNull(sortStrategy, "sortStrategy");
    AuthenticatedPrincipal principal = session.requirePrincipal();
    authorization.require(principal, Permission.SEARCH_FLIGHTS);
    List<FlightSummary> matches =
        transactions.execute(scope -> scope.flights().searchScheduledFlights(criteria));
    return List.copyOf(sortStrategy.sort(matches));
  }

  public Optional<FlightDetails> getFlightDetails(long flightId) {
    AuthenticatedPrincipal principal = session.requirePrincipal();
    authorization.require(principal, Permission.VIEW_FLIGHT_DETAILS);
    if (flightId <= 0) {
      return Optional.empty();
    }
    return transactions.execute(scope -> scope.flights().findFlightDetailsById(flightId));
  }

  public List<FlightDetails> viewFlightSchedules(
      FlightSearchCriteria criteria, FlightScheduleStatus statusFilter) {
    Objects.requireNonNull(criteria, "criteria");
    AuthenticatedPrincipal principal = session.requirePrincipal();
    authorization.require(principal, Permission.VIEW_SCHEDULES);
    return List.copyOf(
        transactions.execute(
            scope -> scope.flights().searchFlightSchedules(criteria, statusFilter)));
  }
}
