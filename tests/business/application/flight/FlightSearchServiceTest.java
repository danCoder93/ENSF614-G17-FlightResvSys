package business.application.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.flight.DepartureTimeSortStrategy;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSortStrategy;
import business.domain.flight.FlightSummary;
import business.domain.flight.PriceSortStrategy;
import business.interfaces.flight.FlightAdminRepository;
import business.interfaces.flight.FlightQueryRepository;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class FlightSearchServiceTest {
  @Test
  void rejectsUnauthenticatedListingSearchDetailsAndSchedules() {
    SessionManager session = new SessionManager();
    FlightSearchService service =
        new FlightSearchService(
            inMemory(List.of(), null, null, null), session, new AuthorizationPolicy());

    AccessFailure listFailure = assertThrows(AccessFailure.class, service::listScheduledFlights);
    assertEquals(AccessFailure.Code.FORBIDDEN, listFailure.code());

    AccessFailure searchFailure =
        assertThrows(
            AccessFailure.class,
            () ->
                service.searchFlights(
                    FlightSearchCriteria.parse("YVR", null, null, null), new PriceSortStrategy()));
    assertEquals(AccessFailure.Code.FORBIDDEN, searchFailure.code());

    AccessFailure detailsFailure =
        assertThrows(AccessFailure.class, () -> service.getFlightDetails(1));
    assertEquals(AccessFailure.Code.FORBIDDEN, detailsFailure.code());

    AccessFailure schedulesFailure =
        assertThrows(
            AccessFailure.class,
            () -> service.viewFlightSchedules(FlightSearchCriteria.empty(), null));
    assertEquals(AccessFailure.Code.FORBIDDEN, schedulesFailure.code());
  }

  @Test
  void allowsCustomerAgentAndAdminToSearchAndViewFlightDetails() {
    FlightSummary sample = sampleFlight(1, "AC112", "2026-12-15T16:00:00Z", 49800);
    FlightDetails sampleDetails =
        new FlightDetails(
            sample, "Boeing 787-9", "DEMO-YVR-YYZ", 3_350_000L, FlightScheduleStatus.SCHEDULED);
    FlightSearchCriteria criteria =
        new FlightSearchCriteria("YVR", "YYZ", LocalDate.of(2026, 12, 15), "AC");

    for (UserRole role : UserRole.values()) {
      SessionManager session = new SessionManager();
      long attempt = session.beginLoginAttempt();
      session.establishIfCurrent(attempt, new AuthenticatedPrincipal(10, role));
      AtomicReference<FlightSearchCriteria> received = new AtomicReference<>();
      FlightSearchService service =
          new FlightSearchService(
              inMemory(List.of(sample), received, null, sampleDetails),
              session,
              new AuthorizationPolicy());

      assertEquals(List.of(sample), service.searchFlights(criteria));
      assertEquals(criteria, received.get());
      assertEquals(List.of(sample), service.listScheduledFlights());
      assertEquals(FlightSearchCriteria.empty(), received.get());
      assertEquals(Optional.of(sampleDetails), service.getFlightDetails(1));
      assertTrue(service.getFlightDetails(999).isEmpty());
      assertTrue(service.getFlightDetails(0).isEmpty());
    }
  }

  @Test
  void allowsOnlyAgentAndAdminToViewFlightSchedules() {
    FlightSummary sample = sampleFlight(1, "AC112", "2026-12-15T16:00:00Z", 49800);
    FlightDetails sampleDetails =
        new FlightDetails(
            sample, "Boeing 787-9", "DEMO-YVR-YYZ", 3_350_000L, FlightScheduleStatus.CANCELLED);
    FlightSearchCriteria criteria = FlightSearchCriteria.parse("YVR", null, null, null);

    SessionManager customerSession = new SessionManager();
    long customerAttempt = customerSession.beginLoginAttempt();
    customerSession.establishIfCurrent(
        customerAttempt, new AuthenticatedPrincipal(1, UserRole.CUSTOMER));
    FlightSearchService customerService =
        new FlightSearchService(
            inMemory(List.of(sample), null, null, sampleDetails),
            customerSession,
            new AuthorizationPolicy());
    AccessFailure forbidden =
        assertThrows(
            AccessFailure.class,
            () -> customerService.viewFlightSchedules(criteria, FlightScheduleStatus.CANCELLED));
    assertEquals(AccessFailure.Code.FORBIDDEN, forbidden.code());

    for (UserRole staffRole : List.of(UserRole.FLIGHT_AGENT, UserRole.SYSTEM_ADMINISTRATOR)) {
      SessionManager staffSession = new SessionManager();
      long attempt = staffSession.beginLoginAttempt();
      staffSession.establishIfCurrent(attempt, new AuthenticatedPrincipal(2, staffRole));
      AtomicReference<FlightSearchCriteria> receivedCriteria = new AtomicReference<>();
      AtomicReference<FlightScheduleStatus> receivedStatus = new AtomicReference<>();
      FlightSearchService staffService =
          new FlightSearchService(
              inMemory(List.of(sample), receivedCriteria, receivedStatus, sampleDetails),
              staffSession,
              new AuthorizationPolicy());

      assertEquals(
          List.of(sampleDetails),
          staffService.viewFlightSchedules(criteria, FlightScheduleStatus.CANCELLED));
      assertEquals(criteria, receivedCriteria.get());
      assertEquals(FlightScheduleStatus.CANCELLED, receivedStatus.get());
    }
  }

  @Test
  void appliesSelectedSortStrategyToMatchingFlights() {
    FlightSummary earlyExpensive = sampleFlight(1, "AC112", "2026-12-15T10:00:00Z", 55000);
    FlightSummary lateCheap = sampleFlight(2, "AC114", "2026-12-15T18:00:00Z", 32000);
    SessionManager session = new SessionManager();
    long attempt = session.beginLoginAttempt();
    session.establishIfCurrent(attempt, new AuthenticatedPrincipal(10, UserRole.CUSTOMER));
    FlightSearchService service =
        new FlightSearchService(
            inMemory(List.of(lateCheap, earlyExpensive), null, null, null),
            session,
            new AuthorizationPolicy());

    assertEquals(
        List.of(earlyExpensive, lateCheap),
        service.searchFlights(FlightSearchCriteria.empty(), new DepartureTimeSortStrategy()));
    assertEquals(
        List.of(lateCheap, earlyExpensive),
        service.searchFlights(FlightSearchCriteria.empty(), new PriceSortStrategy()));

    FlightSortStrategy reverseById =
        flights ->
            flights.stream()
                .sorted((left, right) -> Long.compare(right.flightId(), left.flightId()))
                .toList();
    assertEquals(
        List.of(lateCheap, earlyExpensive),
        service.searchFlights(FlightSearchCriteria.empty(), reverseById));
  }

  private static FlightSummary sampleFlight(
      long id, String number, String departureUtc, long fareMinor) {
    Instant departure = Instant.parse(departureUtc);
    return new FlightSummary(
        id,
        number,
        "AC",
        "Air Canada",
        "YVR",
        "Vancouver International Airport",
        ZoneId.of("America/Vancouver"),
        "YYZ",
        "Toronto Pearson International Airport",
        ZoneId.of("America/Toronto"),
        departure,
        departure.plusSeconds(21600),
        fareMinor,
        "CAD",
        270,
        269);
  }

  private static TransactionBoundary<FlightRepositoryScope> inMemory(
      List<FlightSummary> flights,
      AtomicReference<FlightSearchCriteria> receivedCriteria,
      AtomicReference<FlightScheduleStatus> receivedStatus,
      FlightDetails details) {
    FlightQueryRepository repository =
        new FlightQueryRepository() {
          @Override
          public List<FlightSummary> searchScheduledFlights(FlightSearchCriteria criteria) {
            if (receivedCriteria != null) {
              receivedCriteria.set(criteria);
            }
            return flights;
          }

          @Override
          public List<FlightDetails> searchFlightSchedules(
              FlightSearchCriteria criteria, FlightScheduleStatus statusFilter) {
            if (receivedCriteria != null) {
              receivedCriteria.set(criteria);
            }
            if (receivedStatus != null) {
              receivedStatus.set(statusFilter);
            }
            return details == null ? List.of() : List.of(details);
          }

          @Override
          public Optional<FlightDetails> findFlightDetailsById(long flightId) {
            if (details != null && details.summary().flightId() == flightId) {
              return Optional.of(details);
            }
            return Optional.empty();
          }
        };
    FlightRepositoryScope scope =
        new FlightRepositoryScope() {
          @Override
          public FlightQueryRepository flights() {
            return repository;
          }

          @Override
          public FlightAdminRepository admin() {
            return null;
          }
        };
    return new TransactionBoundary<>() {
      @Override
      public <T> T execute(TransactionWork<FlightRepositoryScope, T> work) {
        return work.execute(scope);
      }
    };
  }
}
