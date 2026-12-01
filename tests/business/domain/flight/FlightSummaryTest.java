package business.domain.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class FlightSummaryTest {
  @Test
  void trimsTextFieldsAndAcceptsValidFlightSummary() {
    FlightSummary summary =
        new FlightSummary(
            1,
            " AC112 ",
            " AC ",
            " Air Canada ",
            " YVR ",
            " Vancouver International Airport ",
            ZoneId.of("America/Vancouver"),
            " YYZ ",
            " Toronto Pearson International Airport ",
            ZoneId.of("America/Toronto"),
            Instant.parse("2026-12-15T16:00:00Z"),
            Instant.parse("2026-12-15T22:00:00Z"),
            49800,
            " CAD ",
            270,
            269);

    assertEquals("AC112", summary.flightNumber());
    assertEquals("AC", summary.airlineCode());
    assertEquals("YVR", summary.originCode());
    assertEquals("YYZ", summary.destinationCode());
    assertEquals("CAD", summary.fareCurrency());
  }

  @Test
  void rejectsInvalidTimesAndSeatCounts() {
    Instant departure = Instant.parse("2026-12-15T16:00:00Z");

    assertThrows(
        IllegalArgumentException.class,
        () ->
            new FlightSummary(
                1,
                "AC112",
                "AC",
                "Air Canada",
                "YVR",
                "Vancouver",
                ZoneId.of("America/Vancouver"),
                "YYZ",
                "Toronto",
                ZoneId.of("America/Toronto"),
                departure,
                departure,
                49800,
                "CAD",
                270,
                270));

    assertThrows(
        IllegalArgumentException.class,
        () ->
            new FlightSummary(
                1,
                "AC112",
                "AC",
                "Air Canada",
                "YVR",
                "Vancouver",
                ZoneId.of("America/Vancouver"),
                "YYZ",
                "Toronto",
                ZoneId.of("America/Toronto"),
                departure,
                Instant.parse("2026-12-15T22:00:00Z"),
                49800,
                "CAD",
                270,
                271));
  }
}
