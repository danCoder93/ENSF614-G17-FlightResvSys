package presentation.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.flight.DepartureTimeSortStrategy;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSortStrategy;
import business.domain.flight.FlightSummary;
import business.domain.flight.PriceSortStrategy;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class FlightsPanelTest {
  private record SubmittedSearch(FlightSearchCriteria criteria, FlightSortStrategy strategy) {}

  @Test
  @SuppressWarnings("unchecked")
  void populatesTableSubmitsFiltersAndAppliesSortDropdownSelections() throws Exception {
    List<SubmittedSearch> submitted = new ArrayList<>();
    List<Long> selectedFlightIds = new ArrayList<>();
    FlightSummary flight = sampleSummary(42, 269);

    SwingUtilities.invokeAndWait(
        () -> {
          FlightsPanel panel =
              new FlightsPanel(
                  (criteria, strategy) -> submitted.add(new SubmittedSearch(criteria, strategy)),
                  selectedFlightIds::add);
          panel.showFlights(List.of(flight), false);

          JTable table = find(panel, "flights.table", JTable.class);
          assertEquals(1, table.getRowCount());
          assertEquals("AC112", table.getValueAt(0, 0));
          assertEquals("Air Canada (AC)", table.getValueAt(0, 1));
          assertEquals("YVR -> YYZ", table.getValueAt(0, 2));
          assertEquals("CAD 498.00", table.getValueAt(0, 5));
          assertEquals("269 / 270", table.getValueAt(0, 6));
          assertFalse(table.getModel().isCellEditable(0, 0));

          // Selecting a row triggers onSelectFlight with that flight's ID.
          table.setRowSelectionInterval(0, 0);
          assertEquals(List.of(42L), selectedFlightIds);

          JLabel status = find(panel, "flights.status", JLabel.class);
          assertEquals("Showing 1 scheduled flight.", status.getText());

          JTextField origin = find(panel, "flights.filter.origin", JTextField.class);
          JTextField destination = find(panel, "flights.filter.destination", JTextField.class);
          JTextField date = find(panel, "flights.filter.date", JTextField.class);
          JTextField airline = find(panel, "flights.filter.airline", JTextField.class);
          JComboBox<FlightsPanel.SortOption> sort = find(panel, "flights.sort", JComboBox.class);
          AbstractButton search = find(panel, "flights.search", AbstractButton.class);
          AbstractButton clear = find(panel, "flights.clear", AbstractButton.class);
          AbstractButton refresh = find(panel, "flights.refresh", AbstractButton.class);

          assertEquals(FlightsPanel.SortOption.DEPARTURE_TIME, sort.getSelectedItem());
          assertInstanceOf(DepartureTimeSortStrategy.class, panel.selectedSortStrategy());

          origin.setText("YVR");
          destination.setText("YYZ");
          date.setText("2026-12-15");
          airline.setText("AC");
          search.doClick();

          assertEquals(1, submitted.size());
          assertEquals(
              new FlightSearchCriteria("YVR", "YYZ", LocalDate.of(2026, 12, 15), "AC"),
              submitted.get(0).criteria());
          assertInstanceOf(DepartureTimeSortStrategy.class, submitted.get(0).strategy());

          // Switching sort dropdown immediately triggers search with PriceSortStrategy.
          sort.setSelectedItem(FlightsPanel.SortOption.PRICE);
          assertEquals(2, submitted.size());
          assertEquals(submitted.get(0).criteria(), submitted.get(1).criteria());
          assertInstanceOf(PriceSortStrategy.class, submitted.get(1).strategy());

          // Refresh keeps active criteria and selected sort strategy.
          refresh.doClick();
          assertEquals(3, submitted.size());
          assertEquals(submitted.get(1).criteria(), submitted.get(2).criteria());
          assertInstanceOf(PriceSortStrategy.class, submitted.get(2).strategy());

          // Filtered empty results display "No matching flights."
          panel.showFlights(List.of(), true);
          assertEquals(0, table.getRowCount());
          assertEquals("No matching flights.", status.getText());

          // Clear resets inputs and sort option and triggers one unfiltered search.
          clear.doClick();
          assertEquals("", origin.getText());
          assertEquals("", destination.getText());
          assertEquals("", date.getText());
          assertEquals("", airline.getText());
          assertEquals(FlightsPanel.SortOption.DEPARTURE_TIME, sort.getSelectedItem());
          assertEquals(4, submitted.size());
          assertEquals(FlightSearchCriteria.empty(), submitted.get(3).criteria());
          assertInstanceOf(DepartureTimeSortStrategy.class, submitted.get(3).strategy());

          panel.setBusy(true);
          assertFalse(origin.isEnabled());
          assertFalse(destination.isEnabled());
          assertFalse(date.isEnabled());
          assertFalse(airline.isEnabled());
          assertFalse(sort.isEnabled());
          assertFalse(search.isEnabled());
          assertFalse(clear.isEnabled());
          assertFalse(refresh.isEnabled());
          assertFalse(table.isEnabled());
          panel.setBusy(false);
          assertTrue(origin.isEnabled());
          assertTrue(sort.isEnabled());
          assertTrue(search.isEnabled());
          assertTrue(clear.isEnabled());
          assertTrue(refresh.isEnabled());
          assertTrue(table.isEnabled());
        });
  }

  @Test
  void displaysFlightDetailsAndWarnsWhenSelectedFlightIsFull() throws Exception {
    FlightSummary availableSummary = sampleSummary(10, 269);
    FlightDetails availableDetails =
        new FlightDetails(
            availableSummary,
            "Boeing 787-9",
            "DEMO-YVR-YYZ",
            3_350_000L,
            FlightScheduleStatus.SCHEDULED);
    FlightDetails fullDetails =
        new FlightDetails(
            sampleSummary(10, 0),
            "Boeing 787-9",
            "DEMO-YVR-YYZ",
            3_350_000L,
            FlightScheduleStatus.SCHEDULED);

    SwingUtilities.invokeAndWait(
        () -> {
          FlightsPanel panel = new FlightsPanel((ignoredCriteria, ignoredStrategy) -> {}, id -> {});
          panel.showFlights(List.of(availableSummary), false);

          panel.showFlightDetails(availableDetails);
          assertEquals(
              "AC112 - Air Canada (AC)",
              find(panel, "flights.detail.flight", JLabel.class).getText());
          assertEquals("Scheduled", find(panel, "flights.detail.status", JLabel.class).getText());
          assertEquals(
              "Boeing 787-9 (DEMO-YVR-YYZ)",
              find(panel, "flights.detail.aircraft", JLabel.class).getText());
          assertEquals(
              "6h 00m (3,350 km)", find(panel, "flights.detail.duration", JLabel.class).getText());
          assertEquals("CAD 498.00", find(panel, "flights.detail.fare", JLabel.class).getText());
          assertEquals(
              "269 / 270 available", find(panel, "flights.detail.seats", JLabel.class).getText());
          assertTrue(
              find(panel, "flights.detail.availability", JLabel.class)
                  .getText()
                  .contains("Ready to proceed to booking"));

          // Full flight warns the user and updates the table seat count.
          panel.showFlightDetails(fullDetails);
          assertEquals(
              "0 / 270 available", find(panel, "flights.detail.seats", JLabel.class).getText());
          assertTrue(
              find(panel, "flights.detail.availability", JLabel.class)
                  .getText()
                  .contains("flight is full"));
          assertTrue(find(panel, "flights.status", JLabel.class).getText().contains("is full"));
          assertEquals("0 / 270", find(panel, "flights.table", JTable.class).getValueAt(0, 6));

          // Missing/removed flight clears details and explains how to refresh.
          panel.showFlightUnavailable();
          assertEquals("-", find(panel, "flights.detail.flight", JLabel.class).getText());
          assertTrue(
              find(panel, "flights.status", JLabel.class)
                  .getText()
                  .contains("no longer available"));
        });
  }

  @Test
  void customerBookingRequiresCheckedAvailableFlightAndRespectsBusyState() throws Exception {
    List<FlightSummary> booked = new ArrayList<>();
    FlightSummary first = sampleSummary(10, 269);
    FlightSummary second = sampleSummary(11, 0);
    FlightDetails available =
        new FlightDetails(first, "Boeing 787-9", null, null, FlightScheduleStatus.SCHEDULED);
    FlightDetails full =
        new FlightDetails(second, "Boeing 787-9", null, null, FlightScheduleStatus.SCHEDULED);
    FlightDetails cancelled =
        new FlightDetails(first, "Boeing 787-9", null, null, FlightScheduleStatus.CANCELLED);

    SwingUtilities.invokeAndWait(
        () -> {
          FlightsPanel panel = new FlightsPanel((criteria, strategy) -> {}, id -> {}, booked::add);
          panel.showFlights(List.of(first, second));
          JTable table = find(panel, "flights.table", JTable.class);
          AbstractButton book = find(panel, "flights.book", AbstractButton.class);
          assertFalse(book.isEnabled());
          table.setRowSelectionInterval(0, 0);
          assertFalse(book.isEnabled());
          panel.showFlightDetails(available);
          assertTrue(book.isEnabled());
          panel.setBusy(true);
          assertFalse(book.isEnabled());
          panel.setBusy(false);
          book.doClick();
          assertEquals(List.of(first), booked);
          panel.showFlightDetails(cancelled);
          assertFalse(book.isEnabled());
          table.setRowSelectionInterval(1, 1);
          panel.showFlightDetails(available); // Delayed result for the previous selection.
          assertFalse(book.isEnabled());
          panel.showFlightDetails(full);
          assertFalse(book.isEnabled());
          panel.showFlights(List.of(first));
          assertFalse(book.isEnabled());
          // The original two-argument constructor remains available to read-only roles.
          FlightsPanel agent = new FlightsPanel((criteria, strategy) -> {}, id -> {});
          assertThrows(
              IllegalArgumentException.class,
              () -> find(agent, "flights.book", AbstractButton.class));
        });
  }

  @Test
  void invalidDateShowsValidationMessageWithoutRunningSearch() throws Exception {
    List<SubmittedSearch> submitted = new ArrayList<>();

    SwingUtilities.invokeAndWait(
        () -> {
          FlightsPanel panel =
              new FlightsPanel(
                  (criteria, strategy) -> submitted.add(new SubmittedSearch(criteria, strategy)),
                  id -> {});
          find(panel, "flights.filter.date", JTextField.class).setText("12/15/2026");
          find(panel, "flights.search", AbstractButton.class).doClick();

          assertTrue(submitted.isEmpty());
          assertNull(panel.activeCriteria().departureDate());
          String message = find(panel, "flights.status", JLabel.class).getText();
          assertTrue(message.contains("YYYY-MM-DD"));
        });
  }

  @Test
  void formatsZeroDecimalAndTwoDecimalCurrenciesCorrectly() {
    assertEquals("CAD 498.00", FlightsPanel.formatFare(49800, "CAD"));
    assertEquals("USD 329.00", FlightsPanel.formatFare(32900, "USD"));
    assertEquals("VND 2350000", FlightsPanel.formatFare(2350000, "VND"));
    assertEquals("JPY 18500", FlightsPanel.formatFare(18500, "JPY"));
  }

  @Test
  void rendersCellTextLiterallyWithoutInterpretingHtml() throws Exception {
    FlightSummary flight =
        new FlightSummary(
            2,
            "<html>AC1</html>",
            "AC",
            "<html>Air</html>",
            "YVR",
            "Vancouver",
            ZoneId.of("America/Vancouver"),
            "YYZ",
            "Toronto",
            ZoneId.of("America/Toronto"),
            Instant.parse("2026-12-15T16:00:00Z"),
            Instant.parse("2026-12-15T22:00:00Z"),
            10000,
            "CAD",
            100,
            100);

    SwingUtilities.invokeAndWait(
        () -> {
          FlightsPanel panel = new FlightsPanel((ignoredCriteria, ignoredStrategy) -> {}, id -> {});
          panel.showFlights(List.of(flight), false);
          JTable table = find(panel, "flights.table", JTable.class);
          JComponent cell = (JComponent) table.prepareRenderer(table.getCellRenderer(0, 0), 0, 0);
          assertEquals(Boolean.TRUE, cell.getClientProperty("html.disable"));
          assertEquals(
              Boolean.TRUE,
              find(panel, "flights.detail.flight", JLabel.class).getClientProperty("html.disable"));
        });
  }

  private static FlightSummary sampleSummary(long flightId, int availableSeats) {
    return new FlightSummary(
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
        availableSeats);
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
