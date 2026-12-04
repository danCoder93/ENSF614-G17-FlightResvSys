package business.domain.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.domain.access.AccessFailure;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class FlightCreateCommandTest {
  @Test
  void normalizesFlightNumberAndCurrencyOnValidCommand() {
    Instant departure = Instant.parse("2026-12-20T17:00:00Z");
    Instant arrival = Instant.parse("2026-12-20T22:00:00Z");

    FlightCreateCommand command =
        new FlightCreateCommand(" ac205 ", 1, 2, 3, 180, departure, arrival, 49800, " cad ");

    assertEquals("AC205", command.flightNumber());
    assertEquals("CAD", command.fareCurrency());
  }

  @Test
  void rejectsInvalidFlightNumberTimesCapacityFareAndCurrency() {
    Instant departure = Instant.parse("2026-12-20T17:00:00Z");
    Instant arrival = Instant.parse("2026-12-20T22:00:00Z");

    assertValidation(
        () -> new FlightCreateCommand("AC-205", 1, 2, 3, 180, departure, arrival, 49800, "CAD"));
    assertValidation(
        () -> new FlightCreateCommand(" ", 1, 2, 3, 180, departure, arrival, 49800, "CAD"));
    assertValidation(
        () -> new FlightCreateCommand("AC205", 1, 2, 3, 0, departure, arrival, 49800, "CAD"));
    assertValidation(
        () -> new FlightCreateCommand("AC205", 1, 2, 3, 180, departure, departure, 49800, "CAD"));
    assertValidation(
        () -> new FlightCreateCommand("AC205", 1, 2, 3, 180, departure, arrival, -1, "CAD"));
    assertValidation(
        () -> new FlightCreateCommand("AC205", 1, 2, 3, 180, departure, arrival, 49800, "CA1"));
  }

  private static void assertValidation(Runnable action) {
    AccessFailure failure = assertThrows(AccessFailure.class, action::run);
    assertEquals(AccessFailure.Code.VALIDATION, failure.code());
  }
}
