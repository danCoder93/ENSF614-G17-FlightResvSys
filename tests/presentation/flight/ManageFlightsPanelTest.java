package presentation.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightEditData;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSummary;
import business.domain.flight.FlightUpdateCommand;
import business.domain.flight.RouteOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class ManageFlightsPanelTest {
  @Test
  void populatesTableEnablesEditAndRemoveOnSelectionAndRespectsBusyState() throws Exception {
    AtomicInteger reloads = new AtomicInteger();
    AtomicInteger adds = new AtomicInteger();
    List<Long> editedIds = new ArrayList<>();
    List<FlightDetails> removedFlights = new ArrayList<>();
    FlightDetails sample = sampleDetails(42, 269);

    SwingUtilities.invokeAndWait(
        () -> {
          ManageFlightsPanel panel =
              new ManageFlightsPanel(
                  reloads::incrementAndGet,
                  adds::incrementAndGet,
                  editedIds::add,
                  removedFlights::add);
          panel.showFlights(List.of(sample));

          JTable table = find(panel, "manage-flights.table", JTable.class);
          assertEquals(1, table.getRowCount());
          assertEquals("AC112", table.getValueAt(0, 0));
          assertEquals("Air Canada (AC)", table.getValueAt(0, 1));
          assertEquals("YVR -> YYZ", table.getValueAt(0, 2));
          assertEquals("CAD 498.00", table.getValueAt(0, 6));
          assertEquals("Scheduled", table.getValueAt(0, 7));
          assertEquals("1 / 270", table.getValueAt(0, 8));
          assertFalse(table.getModel().isCellEditable(0, 0));

          JComponent cell = (JComponent) table.prepareRenderer(table.getCellRenderer(0, 0), 0, 0);
          assertEquals(Boolean.TRUE, cell.getClientProperty("html.disable"));

          assertEquals(
              "Showing 1 flight.", find(panel, "manage-flights.status", JLabel.class).getText());

          AbstractButton addButton = find(panel, "manage-flights.add", AbstractButton.class);
          AbstractButton editButton = find(panel, "manage-flights.edit", AbstractButton.class);
          AbstractButton removeButton = find(panel, "manage-flights.remove", AbstractButton.class);
          AbstractButton refreshButton =
              find(panel, "manage-flights.refresh", AbstractButton.class);

          assertFalse(editButton.isEnabled());
          assertFalse(removeButton.isEnabled());
          table.setRowSelectionInterval(0, 0);
          assertTrue(editButton.isEnabled());
          assertTrue(removeButton.isEnabled());

          addButton.doClick();
          editButton.doClick();
          removeButton.doClick();
          refreshButton.doClick();
          assertEquals(1, adds.get());
          assertEquals(List.of(42L), editedIds);
          assertEquals(List.of(sample), removedFlights);
          assertEquals(1, reloads.get());

          panel.setBusy(true);
          assertFalse(addButton.isEnabled());
          assertFalse(editButton.isEnabled());
          assertFalse(removeButton.isEnabled());
          assertFalse(refreshButton.isEnabled());
          assertFalse(table.isEnabled());
          panel.setBusy(false);
          assertTrue(addButton.isEnabled());
          assertTrue(editButton.isEnabled());
          assertTrue(removeButton.isEnabled());
          assertTrue(refreshButton.isEnabled());
          assertTrue(table.isEnabled());
        });
  }

  @Test
  void addFlightDialogParsesLocalTimesAndCurrenciesAndRejectsInvalidInputs() {
    AirlineOption airline = new AirlineOption(1, "AC", "Air Canada", true);
    RouteOption route =
        new RouteOption(
            2,
            "YVR",
            "Vancouver International Airport",
            ZoneId.of("America/Vancouver"),
            "YYZ",
            "Toronto Pearson International Airport",
            ZoneId.of("America/Toronto"),
            3_350_000L,
            true);
    AircraftOption aircraft = new AircraftOption(3, "Boeing 787-9", "DEMO-YVR-YYZ", 296, true);

    FlightCreateCommand command =
        AddFlightDialog.parseCommand(
            airline,
            route,
            aircraft,
            "ac205",
            "2026-12-20 08:00",
            "2026-12-20 17:00",
            "250",
            "498.50",
            "cad");
    assertEquals("AC205", command.flightNumber());
    assertEquals(
        LocalDateTime.of(2026, 12, 20, 8, 0).atZone(route.originTimeZone()).toInstant(),
        command.departureAtUtc());
    assertEquals(
        LocalDateTime.of(2026, 12, 20, 17, 0).atZone(route.destinationTimeZone()).toInstant(),
        command.arrivalAtUtc());
    assertEquals(250, command.seatCapacity());
    assertEquals(49850, command.fareMinor());
    assertEquals("CAD", command.fareCurrency());

    assertEquals(19800, AddFlightDialog.parseFareMinor("19800", "JPY"));

    AccessFailure jpyDecimals =
        assertThrows(AccessFailure.class, () -> AddFlightDialog.parseFareMinor("198.5", "JPY"));
    assertEquals(AccessFailure.Code.VALIDATION, jpyDecimals.code());

    AccessFailure tooManySeats =
        assertThrows(
            AccessFailure.class,
            () ->
                AddFlightDialog.parseCommand(
                    airline,
                    route,
                    aircraft,
                    "AC205",
                    "2026-12-20 08:00",
                    "2026-12-20 17:00",
                    "300",
                    "498.00",
                    "CAD"));
    assertEquals(AccessFailure.Code.VALIDATION, tooManySeats.code());

    AccessFailure badTime =
        assertThrows(
            AccessFailure.class,
            () ->
                AddFlightDialog.parseCommand(
                    airline,
                    route,
                    aircraft,
                    "AC205",
                    "2026-12-20",
                    "2026-12-20 17:00",
                    "250",
                    "498.00",
                    "CAD"));
    assertEquals(AccessFailure.Code.VALIDATION, badTime.code());
  }

  @Test
  void editFlightDialogValidatesBookedSeatsBoundsAndFormatsFares() {
    AircraftOption aircraft = new AircraftOption(3, "Boeing 787-9", "DEMO-YVR-YYZ", 296, true);
    FlightDetails details = sampleDetails(42, 260);
    FlightEditData editData = new FlightEditData(details, 1, 3, 2, 10, List.of(aircraft));

    assertEquals("498.00", EditFlightDialog.formatFareInput(49800, "CAD"));
    assertEquals("19800", EditFlightDialog.formatFareInput(19800, "JPY"));

    FlightUpdateCommand command =
        EditFlightDialog.parseCommand(
            editData,
            aircraft,
            FlightScheduleStatus.SCHEDULED,
            "2026-12-20 09:00",
            "2026-12-20 18:00",
            "250",
            "525.00",
            "cad");
    assertEquals(42L, command.flightId());
    assertEquals(2L, command.expectedVersion());
    assertEquals(250, command.seatCapacity());
    assertEquals(52500, command.fareMinor());
    assertEquals("CAD", command.fareCurrency());

    // Capacity below currently booked seats (10) fails validation.
    AccessFailure belowBooked =
        assertThrows(
            AccessFailure.class,
            () ->
                EditFlightDialog.parseCommand(
                    editData,
                    aircraft,
                    FlightScheduleStatus.SCHEDULED,
                    "2026-12-20 09:00",
                    "2026-12-20 18:00",
                    "9",
                    "525.00",
                    "CAD"));
    assertEquals(AccessFailure.Code.VALIDATION, belowBooked.code());
    assertTrue(belowBooked.getMessage().contains("10"));
  }

  private static FlightDetails sampleDetails(long flightId, int availableSeats) {
    return new FlightDetails(
        new FlightSummary(
            flightId,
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
            availableSeats),
        "Boeing 787-9",
        "DEMO-YVR-YYZ",
        3_350_000L,
        FlightScheduleStatus.SCHEDULED);
  }

  private static <T extends JComponent> T find(JComponent root, String name, Class<T> type) {
    if (name.equals(root.getName()) && type.isInstance(root)) {
      return type.cast(root);
    }
    for (java.awt.Component child : root.getComponents()) {
      if (child instanceof JComponent component) {
        try {
          return find(component, name, type);
        } catch (IllegalArgumentException ignored) {
          // Continue searching siblings.
        }
      }
    }
    throw new IllegalArgumentException("Component not found: " + name);
  }
}
