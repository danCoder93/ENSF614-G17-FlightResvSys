package data.jpa.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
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
import java.time.LocalDate;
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

  @Test
  void filtersByOriginDestinationAirlineAndCombinedCriteriaWithoutCodeCollisions(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("flights-filters.db"))) {
      // Exact airport code HAN must match only Hanoi, not Shanghai/Haneda/Changi names.
      List<FlightSummary> hanoiFlights =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchScheduledFlights(FlightSearchCriteria.parse("han", null, null, null)));
      assertEquals(1, hanoiFlights.size());
      assertEquals("VN211", hanoiFlights.getFirst().flightNumber());

      // Exact airline code AC must match only Air Canada, not Cathay Pacific.
      List<FlightSummary> airCanadaFlights =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchScheduledFlights(FlightSearchCriteria.parse(null, null, null, "ac")));
      assertEquals(2, airCanadaFlights.size());
      assertTrue(airCanadaFlights.stream().allMatch(flight -> flight.airlineCode().equals("AC")));

      // Name-based origin and destination search works case-insensitively.
      List<FlightSummary> vancouverToToronto =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchScheduledFlights(
                          FlightSearchCriteria.parse(
                              "vancouver", "toronto", "2026-12-15", "air canada")));
      assertEquals(1, vancouverToToronto.size());
      assertEquals("AC112", vancouverToToronto.getFirst().flightNumber());

      // Wildcard characters are treated literally, not as SQL patterns.
      List<FlightSummary> wildcardSearch =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchScheduledFlights(FlightSearchCriteria.parse("%", null, null, null)));
      assertTrue(wildcardSearch.isEmpty());
    }
  }

  @Test
  void filtersDepartureDateUsingOriginAirportLocalTimeZone(@TempDir Path dir) throws Exception {
    try (Fixture fixture = fixture(dir.resolve("flights-date.db"))) {
      // Move AC112 (YVR, America/Vancouver UTC-8) to 2026-12-16T02:00:00Z -> 2026-12-15 18:00 PST.
      try (Connection connection = fixture.dataSource.getConnection();
          PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE flight "
                      + "SET departure_at_utc = '2026-12-16T02:00:00.000Z', "
                      + "    arrival_at_utc = '2026-12-16T08:00:00.000Z' "
                      + "WHERE flight_number = 'AC112'")) {
        assertEquals(1, statement.executeUpdate());
      }

      List<FlightSummary> dec15 =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchScheduledFlights(
                          new FlightSearchCriteria(
                              "YVR", "YYZ", LocalDate.of(2026, 12, 15), null)));
      assertEquals(1, dec15.size());
      assertEquals("AC112", dec15.getFirst().flightNumber());

      List<FlightSummary> dec16 =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchScheduledFlights(
                          new FlightSearchCriteria(
                              "YVR", "YYZ", LocalDate.of(2026, 12, 16), null)));
      assertTrue(dec16.isEmpty());
    }
  }

  @Test
  void loadsFlightDetailsWithAircraftStatusAndDetectsFullFlight(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("flights-details.db"))) {
      FlightSummary ac112 =
          fixture.transactions.execute(
              scope ->
                  findByNumber(
                      scope
                          .flights()
                          .searchScheduledFlights(
                              FlightSearchCriteria.parse("YVR", "YYZ", null, "AC")),
                      "AC112"));

      FlightDetails details =
          fixture
              .transactions
              .execute(scope -> scope.flights().findFlightDetailsById(ac112.flightId()))
              .orElseThrow();

      assertEquals("Boeing 787-9", details.aircraftModel());
      assertEquals("DEMO-YVR-YYZ", details.aircraftRegistration());
      assertEquals(3_350_000L, details.routeDistanceMeters());
      assertEquals(FlightScheduleStatus.SCHEDULED, details.status());
      assertEquals(ac112.seatCapacity() - 1, details.summary().availableSeats());
      assertTrue(details.hasAvailableSeats());
      assertTrue(details.isBookable());

      // Reduce seat_capacity to match the 1 active reservation so the flight becomes full.
      try (Connection connection = fixture.dataSource.getConnection();
          PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE flight SET seat_capacity = 1 WHERE flight_id = ?")) {
        statement.setLong(1, ac112.flightId());
        assertEquals(1, statement.executeUpdate());
      }

      FlightDetails fullDetails =
          fixture
              .transactions
              .execute(scope -> scope.flights().findFlightDetailsById(ac112.flightId()))
              .orElseThrow();
      assertEquals(0, fullDetails.summary().availableSeats());
      assertFalse(fullDetails.hasAvailableSeats());
      assertFalse(fullDetails.isBookable());

      assertTrue(
          fixture
              .transactions
              .execute(scope -> scope.flights().findFlightDetailsById(999_999L))
              .isEmpty());
    }
  }

  @Test
  void searchesFlightSchedulesAcrossAllStatusesAndFiltersByStatusAndCriteria(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("flights-schedules.db"))) {
      try (Connection connection = fixture.dataSource.getConnection();
          PreparedStatement cancelAc =
              connection.prepareStatement(
                  "UPDATE flight SET flight_status = 'CANCELLED' WHERE flight_number = 'AC112'");
          PreparedStatement departDl =
              connection.prepareStatement(
                  "UPDATE flight SET flight_status = 'DEPARTED' WHERE flight_number = 'DL1021'")) {
        assertEquals(1, cancelAc.executeUpdate());
        assertEquals(1, departDl.executeUpdate());
      }

      List<FlightDetails> allSchedules =
          fixture.transactions.execute(
              scope -> scope.flights().searchFlightSchedules(FlightSearchCriteria.empty(), null));
      assertEquals(54, allSchedules.size());

      List<FlightDetails> cancelledOnly =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchFlightSchedules(
                          FlightSearchCriteria.empty(), FlightScheduleStatus.CANCELLED));
      assertEquals(1, cancelledOnly.size());
      assertEquals("AC112", cancelledOnly.getFirst().summary().flightNumber());
      assertEquals(FlightScheduleStatus.CANCELLED, cancelledOnly.getFirst().status());
      assertEquals("Boeing 787-9", cancelledOnly.getFirst().aircraftModel());
      assertEquals(
          cancelledOnly.getFirst().summary().seatCapacity() - 1,
          cancelledOnly.getFirst().summary().availableSeats());

      List<FlightDetails> departedDelta =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchFlightSchedules(
                          FlightSearchCriteria.parse("ATL", "DFW", "2026-12-15", "DL"),
                          FlightScheduleStatus.DEPARTED));
      assertEquals(1, departedDelta.size());
      assertEquals("DL1021", departedDelta.getFirst().summary().flightNumber());
      assertEquals(
          departedDelta.getFirst().summary().seatCapacity() - 2,
          departedDelta.getFirst().summary().availableSeats());

      List<FlightDetails> scheduledOnly =
          fixture.transactions.execute(
              scope ->
                  scope
                      .flights()
                      .searchFlightSchedules(
                          FlightSearchCriteria.empty(), FlightScheduleStatus.SCHEDULED));
      assertEquals(52, scheduledOnly.size());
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
