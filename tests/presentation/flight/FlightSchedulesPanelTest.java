package presentation.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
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

class FlightSchedulesPanelTest {
  private record SubmittedQuery(FlightSearchCriteria criteria, FlightScheduleStatus status) {}

  @Test
  @SuppressWarnings("unchecked")
  void populatesTimetableAndFiltersByCriteriaAndStatus() throws Exception {
    List<SubmittedQuery> submitted = new ArrayList<>();
    FlightDetails sample =
        new FlightDetails(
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
                268),
            "Boeing 787-9",
            "DEMO-YVR-YYZ",
            3_350_000L,
            FlightScheduleStatus.DEPARTED);

    SwingUtilities.invokeAndWait(
        () -> {
          FlightSchedulesPanel panel =
              new FlightSchedulesPanel(
                  (criteria, statusFilter) ->
                      submitted.add(new SubmittedQuery(criteria, statusFilter)));
          panel.showSchedules(List.of(sample), false);

          JTable table = find(panel, "schedules.table", JTable.class);
          assertEquals(1, table.getRowCount());
          assertEquals("AC112", table.getValueAt(0, 0));
          assertEquals("Air Canada (AC)", table.getValueAt(0, 1));
          assertEquals("YVR -> YYZ", table.getValueAt(0, 2));
          assertEquals("Boeing 787-9 (DEMO-YVR-YYZ)", table.getValueAt(0, 5));
          assertEquals("Departed", table.getValueAt(0, 6));
          assertEquals("2 / 270", table.getValueAt(0, 7));
          assertFalse(table.getModel().isCellEditable(0, 0));

          JComponent cell = (JComponent) table.prepareRenderer(table.getCellRenderer(0, 0), 0, 0);
          assertEquals(Boolean.TRUE, cell.getClientProperty("html.disable"));

          JTextField origin = find(panel, "schedules.filter.origin", JTextField.class);
          JTextField destination = find(panel, "schedules.filter.destination", JTextField.class);
          JTextField date = find(panel, "schedules.filter.date", JTextField.class);
          JTextField airline = find(panel, "schedules.filter.airline", JTextField.class);
          JComboBox<FlightSchedulesPanel.StatusFilter> statusSelector =
              find(panel, "schedules.filter.status", JComboBox.class);
          AbstractButton filter = find(panel, "schedules.search", AbstractButton.class);
          AbstractButton clear = find(panel, "schedules.clear", AbstractButton.class);
          AbstractButton refresh = find(panel, "schedules.refresh", AbstractButton.class);

          assertEquals(FlightSchedulesPanel.StatusFilter.ALL, statusSelector.getSelectedItem());
          assertNull(panel.selectedStatus());

          origin.setText("YVR");
          destination.setText("YYZ");
          date.setText("2026-12-15");
          airline.setText("AC");
          filter.doClick();

          assertEquals(1, submitted.size());
          assertEquals(
              new FlightSearchCriteria("YVR", "YYZ", LocalDate.of(2026, 12, 15), "AC"),
              submitted.get(0).criteria());
          assertNull(submitted.get(0).status());

          // Changing status dropdown immediately triggers a filtered schedule query.
          statusSelector.setSelectedItem(FlightSchedulesPanel.StatusFilter.CANCELLED);
          assertEquals(2, submitted.size());
          assertEquals(submitted.get(0).criteria(), submitted.get(1).criteria());
          assertEquals(FlightScheduleStatus.CANCELLED, submitted.get(1).status());

          // Refresh preserves current criteria and status filter.
          refresh.doClick();
          assertEquals(3, submitted.size());
          assertEquals(FlightScheduleStatus.CANCELLED, submitted.get(2).status());

          // Empty filtered results show a clear empty-schedule message.
          panel.showSchedules(List.of(), true);
          assertEquals(0, table.getRowCount());
          assertEquals(
              "No matching flights in schedule.",
              find(panel, "schedules.status", JLabel.class).getText());

          // Clear resets inputs and status filter and triggers one unfiltered query.
          clear.doClick();
          assertEquals("", origin.getText());
          assertEquals("", destination.getText());
          assertEquals("", date.getText());
          assertEquals("", airline.getText());
          assertEquals(FlightSchedulesPanel.StatusFilter.ALL, statusSelector.getSelectedItem());
          assertEquals(4, submitted.size());
          assertEquals(FlightSearchCriteria.empty(), submitted.get(3).criteria());
          assertNull(submitted.get(3).status());

          panel.setBusy(true);
          assertFalse(origin.isEnabled());
          assertFalse(statusSelector.isEnabled());
          assertFalse(filter.isEnabled());
          assertFalse(clear.isEnabled());
          assertFalse(refresh.isEnabled());
          assertFalse(table.isEnabled());
          panel.setBusy(false);
          assertTrue(origin.isEnabled());
          assertTrue(statusSelector.isEnabled());
          assertTrue(filter.isEnabled());
          assertTrue(clear.isEnabled());
          assertTrue(refresh.isEnabled());
          assertTrue(table.isEnabled());
        });
  }

  @Test
  void invalidDateShowsValidationMessageWithoutQuerying() throws Exception {
    List<SubmittedQuery> submitted = new ArrayList<>();

    SwingUtilities.invokeAndWait(
        () -> {
          FlightSchedulesPanel panel =
              new FlightSchedulesPanel(
                  (criteria, statusFilter) ->
                      submitted.add(new SubmittedQuery(criteria, statusFilter)));
          find(panel, "schedules.filter.date", JTextField.class).setText("15-12-2026");
          find(panel, "schedules.search", AbstractButton.class).doClick();

          assertTrue(submitted.isEmpty());
          assertTrue(
              find(panel, "schedules.status", JLabel.class).getText().contains("YYYY-MM-DD"));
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
