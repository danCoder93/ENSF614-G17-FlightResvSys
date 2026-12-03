package business.domain.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class FlightDetailsTest {
  @Test
  void evaluatesDurationAvailabilityAndBookability() {
    FlightDetails available =
        new FlightDetails(
            summary(269),
            " Boeing 787-9 ",
            " DEMO-YVR-YYZ ",
            3_350_000L,
            FlightScheduleStatus.SCHEDULED);
    assertEquals("Boeing 787-9", available.aircraftModel());
    assertEquals("DEMO-YVR-YYZ", available.aircraftRegistration());
    assertEquals(Duration.ofHours(6), available.duration());
    assertTrue(available.hasAvailableSeats());
    assertTrue(available.isBookable());

    FlightDetails full =
        new FlightDetails(summary(0), "Boeing 787-9", "  ", null, FlightScheduleStatus.SCHEDULED);
    assertNull(full.aircraftRegistration());
    assertFalse(full.hasAvailableSeats());
    assertFalse(full.isBookable());

    FlightDetails cancelled =
        new FlightDetails(summary(100), "Boeing 787-9", null, null, FlightScheduleStatus.CANCELLED);
    assertTrue(cancelled.hasAvailableSeats());
    assertFalse(cancelled.isBookable());
  }

  @Test
  void rejectsBlankAircraftModelOrNonPositiveDistance() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new FlightDetails(summary(10), "   ", null, null, FlightScheduleStatus.SCHEDULED));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new FlightDetails(
                summary(10), "Boeing 787-9", null, 0L, FlightScheduleStatus.SCHEDULED));
  }

  private static FlightSummary summary(int availableSeats) {
    return new FlightSummary(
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
        availableSeats);
  }
}
