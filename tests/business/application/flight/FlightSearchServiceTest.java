package business.application.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.application.access.SessionManager;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import business.interfaces.flight.FlightQueryRepository;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class FlightSearchServiceTest {
  @Test
  void rejectsUnauthenticatedListingAndSearch() {
    SessionManager session = new SessionManager();
    FlightSearchService service =
        new FlightSearchService(inMemory(List.of(), null), session, new AuthorizationPolicy());

    AccessFailure listFailure = assertThrows(AccessFailure.class, service::listScheduledFlights);
    assertEquals(AccessFailure.Code.FORBIDDEN, listFailure.code());

    AccessFailure searchFailure =
        assertThrows(
            AccessFailure.class,
            () -> service.searchFlights(FlightSearchCriteria.parse("YVR", null, null, null)));
    assertEquals(AccessFailure.Code.FORBIDDEN, searchFailure.code());
  }

  @Test
  void allowsCustomerAgentAndAdminToSearchFlightsAndForwardsCriteria() {
    FlightSummary sample =
        new FlightSummary(
            1,
            "AC112",
            "AC",
            "Air Canada",
            "YVR",
            "Vancouver International Airport",
            ZoneId.of("America/Vancouver"),
            "YYZ",
            "Toronto Pearson International Airport",
            ZoneId.of("America/Toronto"),
            Instant.parse("2026-12-15T16:00:00Z"),
            Instant.parse("2026-12-15T22:00:00Z"),
            49800,
            "CAD",
            270,
            269);
    FlightSearchCriteria criteria =
        new FlightSearchCriteria("YVR", "YYZ", LocalDate.of(2026, 12, 15), "AC");

    for (UserRole role : UserRole.values()) {
      SessionManager session = new SessionManager();
      long attempt = session.beginLoginAttempt();
      session.establishIfCurrent(attempt, new AuthenticatedPrincipal(10, role));
      AtomicReference<FlightSearchCriteria> received = new AtomicReference<>();
      FlightSearchService service =
          new FlightSearchService(
              inMemory(List.of(sample), received), session, new AuthorizationPolicy());

      assertEquals(List.of(sample), service.searchFlights(criteria));
      assertEquals(criteria, received.get());
      assertEquals(List.of(sample), service.listScheduledFlights());
      assertEquals(FlightSearchCriteria.empty(), received.get());
    }
  }

  private static TransactionBoundary<FlightRepositoryScope> inMemory(
      List<FlightSummary> flights, AtomicReference<FlightSearchCriteria> receivedCriteria) {
    FlightQueryRepository repository =
        criteria -> {
          if (receivedCriteria != null) {
            receivedCriteria.set(criteria);
          }
          return flights;
        };
    FlightRepositoryScope scope = () -> repository;
    return new TransactionBoundary<>() {
      @Override
      public <T> T execute(TransactionWork<FlightRepositoryScope, T> work) {
        return work.execute(scope);
      }
    };
  }
}
