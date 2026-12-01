package presentation.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class FlightsPanelTest {
  @Test
  void populatesTableDisablesEditingAndSubmitsSearchClearAndRefresh() throws Exception {
    List<FlightSearchCriteria> submitted = new ArrayList<>();
    FlightSummary flight =
        new FlightSummary(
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
            269);

    SwingUtilities.invokeAndWait(
        () -> {
          FlightsPanel panel = new FlightsPanel(submitted::add);
          panel.showFlights(List.of(flight), false);

          JTable table = find(panel, "flights.table", JTable.class);
          assertEquals(1, table.getRowCount());
          assertEquals("AC112", table.getValueAt(0, 0));
          assertEquals("Air Canada (AC)", table.getValueAt(0, 1));
          assertEquals("YVR -> YYZ", table.getValueAt(0, 2));
          assertEquals("CAD 498.00", table.getValueAt(0, 5));
          assertEquals("269 / 270", table.getValueAt(0, 6));
          assertFalse(table.getModel().isCellEditable(0, 0));

          JLabel status = find(panel, "flights.status", JLabel.class);
          assertEquals("Showing 1 scheduled flight.", status.getText());

          JTextField origin = find(panel, "flights.filter.origin", JTextField.class);
          JTextField destination = find(panel, "flights.filter.destination", JTextField.class);
          JTextField date = find(panel, "flights.filter.date", JTextField.class);
          JTextField airline = find(panel, "flights.filter.airline", JTextField.class);
          AbstractButton search = find(panel, "flights.search", AbstractButton.class);
          AbstractButton clear = find(panel, "flights.clear", AbstractButton.class);
          AbstractButton refresh = find(panel, "flights.refresh", AbstractButton.class);

          origin.setText("YVR");
          destination.setText("YYZ");
          date.setText("2026-12-15");
          airline.setText("AC");
          search.doClick();

          assertEquals(1, submitted.size());
          assertEquals(
              new FlightSearchCriteria("YVR", "YYZ", LocalDate.of(2026, 12, 15), "AC"),
              submitted.getFirst());

          // Refresh re-runs active search criteria.
          refresh.doClick();
          assertEquals(2, submitted.size());
          assertEquals(submitted.get(0), submitted.get(1));

          // Filtered empty results display "No matching flights."
          panel.showFlights(List.of(), true);
          assertEquals(0, table.getRowCount());
          assertEquals("No matching flights.", status.getText());

          // Clear resets inputs and triggers an unfiltered search.
          clear.doClick();
          assertEquals("", origin.getText());
          assertEquals("", destination.getText());
          assertEquals("", date.getText());
          assertEquals("", airline.getText());
          assertEquals(3, submitted.size());
          assertEquals(FlightSearchCriteria.empty(), submitted.get(2));

          panel.setBusy(true);
          assertFalse(origin.isEnabled());
          assertFalse(destination.isEnabled());
          assertFalse(date.isEnabled());
          assertFalse(airline.isEnabled());
          assertFalse(search.isEnabled());
          assertFalse(clear.isEnabled());
          assertFalse(refresh.isEnabled());
          assertFalse(table.isEnabled());
          panel.setBusy(false);
          assertTrue(origin.isEnabled());
          assertTrue(search.isEnabled());
          assertTrue(clear.isEnabled());
          assertTrue(refresh.isEnabled());
          assertTrue(table.isEnabled());
        });
  }

  @Test
  void invalidDateShowsValidationMessageWithoutRunningSearch() throws Exception {
    List<FlightSearchCriteria> submitted = new ArrayList<>();

    SwingUtilities.invokeAndWait(
        () -> {
          FlightsPanel panel = new FlightsPanel(submitted::add);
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
          FlightsPanel panel = new FlightsPanel(ignored -> {});
          panel.showFlights(List.of(flight), false);
          JTable table = find(panel, "flights.table", JTable.class);
          JComponent cell = (JComponent) table.prepareRenderer(table.getCellRenderer(0, 0), 0, 0);
          assertEquals(Boolean.TRUE, cell.getClientProperty("html.disable"));
        });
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
