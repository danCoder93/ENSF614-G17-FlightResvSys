package business.domain.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.domain.access.AccessFailure;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class FlightUpdateCommandTest {
  @Test
  void normalizesCurrencyAndAcceptsValidUpdateCommand() {
    Instant departure = Instant.parse("2026-12-20T17:00:00Z");
    Instant arrival = Instant.parse("2026-12-20T22:00:00Z");

    FlightUpdateCommand command =
        new FlightUpdateCommand(
            5, 2, 3, 180, departure, arrival, 49800, " cad ", FlightScheduleStatus.SCHEDULED);

    assertEquals("CAD", command.fareCurrency());
    assertEquals(FlightScheduleStatus.SCHEDULED, command.status());
  }

  @Test
  void rejectsInvalidIdsCapacityTimesFareCurrencyAndStatus() {
    Instant departure = Instant.parse("2026-12-20T17:00:00Z");
    Instant arrival = Instant.parse("2026-12-20T22:00:00Z");

    assertValidation(
        () ->
            new FlightUpdateCommand(
                0, 0, 3, 180, departure, arrival, 49800, "CAD", FlightScheduleStatus.SCHEDULED));
    assertValidation(
        () ->
            new FlightUpdateCommand(
                5, 0, 3, 0, departure, arrival, 49800, "CAD", FlightScheduleStatus.SCHEDULED));
    assertValidation(
        () ->
            new FlightUpdateCommand(
                5, 0, 3, 180, departure, departure, 49800, "CAD", FlightScheduleStatus.SCHEDULED));
    assertValidation(
        () ->
            new FlightUpdateCommand(
                5, 0, 3, 180, departure, arrival, -1, "CAD", FlightScheduleStatus.SCHEDULED));
    assertValidation(
        () ->
            new FlightUpdateCommand(
                5, 0, 3, 180, departure, arrival, 49800, "12A", FlightScheduleStatus.SCHEDULED));
    assertValidation(
        () -> new FlightUpdateCommand(5, 0, 3, 180, departure, arrival, 49800, "CAD", null));
  }

  private static void assertValidation(Runnable action) {
    AccessFailure failure = assertThrows(AccessFailure.class, action::run);
    assertEquals(AccessFailure.Code.VALIDATION, failure.code());
  }
}
