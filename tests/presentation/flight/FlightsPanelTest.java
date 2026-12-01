package presentation.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.flight.FlightSummary;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class FlightsPanelTest {
  @Test
  void populatesTableDisablesEditingAndTriggersReloadOnRefresh() throws Exception {
    AtomicInteger reloads = new AtomicInteger();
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
          FlightsPanel panel = new FlightsPanel(reloads::incrementAndGet);
          panel.showFlights(List.of(flight));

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

          AbstractButton refresh = find(panel, "flights.refresh", AbstractButton.class);
          refresh.doClick();
          assertEquals(1, reloads.get());

          panel.setBusy(true);
          assertFalse(refresh.isEnabled());
          assertFalse(table.isEnabled());
          panel.setBusy(false);
          assertTrue(refresh.isEnabled());
          assertTrue(table.isEnabled());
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
          FlightsPanel panel = new FlightsPanel(() -> {});
          panel.showFlights(List.of(flight));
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
