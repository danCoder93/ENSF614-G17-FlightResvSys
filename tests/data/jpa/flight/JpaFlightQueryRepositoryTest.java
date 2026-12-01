package data.jpa.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.flight.FlightSummary;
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
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JpaFlightQueryRepositoryTest {
  @Test
  void loadsSeededScheduledFlightsAndComputesAvailableSeatsFromActiveReservations(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("flights-query.db"))) {
      List<FlightSummary> flights =
          fixture.transactions.execute(scope -> scope.flights().findScheduledFlights());

      assertEquals(54, flights.size());

      FlightSummary confirmedFlight = findByNumber(flights, "DL1021");
      assertEquals("ATL", confirmedFlight.originCode());
      assertEquals("DFW", confirmedFlight.destinationCode());
      assertEquals(confirmedFlight.seatCapacity() - 2, confirmedFlight.availableSeats());

      FlightSummary pendingFlight = findByNumber(flights, "AC112");
      assertEquals("YVR", pendingFlight.originCode());
      assertEquals("YYZ", pendingFlight.destinationCode());
      assertEquals(pendingFlight.seatCapacity() - 1, pendingFlight.availableSeats());

      FlightSummary cancelledReservationFlight = findByNumber(flights, "CX450");
      assertEquals(
          cancelledReservationFlight.seatCapacity(), cancelledReservationFlight.availableSeats());
    }
  }

  @Test
  void excludesNonScheduledFlights(@TempDir Path dir) throws Exception {
    try (Fixture fixture = fixture(dir.resolve("flights-status.db"))) {
      try (Connection connection = fixture.dataSource.getConnection();
          PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE flight SET flight_status = 'CANCELLED' WHERE flight_number = 'AC112'")) {
        assertEquals(1, statement.executeUpdate());
      }

      List<FlightSummary> flights =
          fixture.transactions.execute(scope -> scope.flights().findScheduledFlights());

      assertEquals(53, flights.size());
      assertTrue(flights.stream().noneMatch(flight -> flight.flightNumber().equals("AC112")));
    }
  }

  private static FlightSummary findByNumber(List<FlightSummary> flights, String flightNumber) {
    return flights.stream()
        .filter(flight -> flight.flightNumber().equals(flightNumber))
        .findFirst()
        .orElseThrow();
  }

  private static Fixture fixture(Path databasePath) throws Exception {
    var dataSource = SqliteDataSourceFactory.create(new DatabaseSettings(databasePath));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory entityManagerFactory = JpaBootstrap.createEntityManagerFactory(dataSource);
    TransactionBoundary<FlightRepositoryScope> transactions =
        new JpaTransactionBoundary<>(entityManagerFactory, JpaFlightRepositoryScope::new);
    return new Fixture(dataSource, entityManagerFactory, transactions);
  }

  private record Fixture(
      org.sqlite.SQLiteDataSource dataSource,
      EntityManagerFactory entityManagerFactory,
      TransactionBoundary<FlightRepositoryScope> transactions)
      implements AutoCloseable {
    @Override
    public void close() {
      entityManagerFactory.close();
    }
  }
}
