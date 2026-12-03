package data.jpa.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.application.flight.FlightAdminService;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightReferenceData;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import business.domain.flight.RouteOption;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JpaFlightAdminRepositoryTest {
  @Test
  void loadsActiveReferenceOptionsAndPersistsNewFlightAcrossRestarts(@TempDir Path dir)
      throws Exception {
    Path dbPath = dir.resolve("admin-flights.db");
    var dataSource = SqliteDataSourceFactory.create(new DatabaseSettings(dbPath));
    DatabaseMigrator.migrate(dataSource);

    // Retire one route and deactivate one airline to verify active-only filtering.
    try (Connection connection = dataSource.getConnection();
        PreparedStatement retireRoute =
            connection.prepareStatement(
                "UPDATE route SET route_status = 'RETIRED' "
                    + "WHERE origin_airport_code = 'BCN' AND destination_airport_code = 'PMI'");
        PreparedStatement deactivateAirline =
            connection.prepareStatement(
                "UPDATE airline SET active = 0 WHERE airline_code = 'VY'")) {
      assertEquals(1, retireRoute.executeUpdate());
      assertEquals(1, deactivateAirline.executeUpdate());
    }

    long createdFlightId;
    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> transactions =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      SessionManager session = new SessionManager();
      long attempt = session.beginLoginAttempt();
      session.establishIfCurrent(
          attempt, new AuthenticatedPrincipal(5, UserRole.SYSTEM_ADMINISTRATOR));
      FlightAdminService adminService =
          new FlightAdminService(transactions, session, new AuthorizationPolicy());

      FlightReferenceData referenceData = adminService.loadCreateOptions();
      assertEquals(20, referenceData.activeAirlines().size());
      assertEquals(53, referenceData.activeRoutes().size());
      assertEquals(27, referenceData.activeAircraft().size());
      assertTrue(
          referenceData.activeAirlines().stream().noneMatch(a -> a.airlineCode().equals("VY")));

      AirlineOption airCanada =
          referenceData.activeAirlines().stream()
              .filter(a -> a.airlineCode().equals("AC"))
              .findFirst()
              .orElseThrow();
      RouteOption yvrYyz =
          referenceData.activeRoutes().stream()
              .filter(r -> r.originCode().equals("YVR") && r.destinationCode().equals("YYZ"))
              .findFirst()
              .orElseThrow();
      AircraftOption aircraft =
          referenceData.activeAircraft().stream()
              .filter(a -> "DEMO-YVR-YYZ".equals(a.registrationCode()))
              .findFirst()
              .orElseThrow();

      Instant departure = Instant.parse("2026-12-20T17:00:00Z");
      Instant arrival = Instant.parse("2026-12-20T23:00:00Z");
      FlightCreateCommand command =
          new FlightCreateCommand(
              "AC999",
              airCanada.airlineId(),
              yvrYyz.routeId(),
              aircraft.aircraftId(),
              250,
              departure,
              arrival,
              51500,
              "CAD");

      boolean existsBefore =
          transactions.execute(
              scope -> scope.admin().existsFlight(airCanada.airlineId(), "AC999", departure));
      assertFalse(existsBefore);

      FlightDetails created = adminService.createFlight(command);
      createdFlightId = created.summary().flightId();
      assertEquals("AC999", created.summary().flightNumber());
      assertEquals(250, created.summary().seatCapacity());
      assertEquals(250, created.summary().availableSeats());
      assertEquals(FlightScheduleStatus.SCHEDULED, created.status());

      boolean existsAfter =
          transactions.execute(
              scope -> scope.admin().existsFlight(airCanada.airlineId(), "AC999", departure));
      assertTrue(existsAfter);
    }

    // Reopen EntityManagerFactory to confirm SQLite durability and visibility in search.
    try (EntityManagerFactory emf = JpaBootstrap.createEntityManagerFactory(dataSource)) {
      TransactionBoundary<FlightRepositoryScope> transactions =
          new JpaTransactionBoundary<>(emf, JpaFlightRepositoryScope::new);
      List<FlightSummary> found =
          transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchScheduledFlights(
                          FlightSearchCriteria.parse("YVR", "YYZ", "2026-12-20", "AC")));
      assertEquals(1, found.size());
      assertEquals(createdFlightId, found.getFirst().flightId());
      assertEquals("AC999", found.getFirst().flightNumber());
      assertEquals(51500, found.getFirst().fareMinor());
    }
  }
}
