package presentation.flight;

import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSummary;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** Read-only flight schedule timetable across all flight statuses for agents and administrators. */
public final class FlightSchedulesPanel extends JPanel {
  private static final String[] COLUMNS = {
    "Flight",
    "Airline",
    "Route",
    "Departure (Local)",
    "Arrival (Local)",
    "Aircraft",
    "Status",
    "Booked / Capacity"
  };

  private final DefaultTableModel model =
      new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
          return false;
        }
      };
  private final JTextField originField =
      filterField("schedules.filter.origin", "Code or airport (e.g. YVR)");
  private final JTextField destinationField =
      filterField("schedules.filter.destination", "Code or airport (e.g. YYZ)");
  private final JTextField dateField =
      filterField("schedules.filter.date", "YYYY-MM-DD (e.g. 2026-12-15)");
  private final JTextField airlineField =
      filterField("schedules.filter.airline", "Code or name (e.g. AC)");
  private final JComboBox<StatusFilter> statusSelector = new JComboBox<>(StatusFilter.values());
  private final JButton filter = new JButton("Filter");
  private final JButton clear = new JButton("Clear");
  private final JTable table = new JTable(model);
  private final JButton refresh = new JButton("Refresh schedules");
  private final JLabel status = new JLabel(" ");
  private final BiConsumer<FlightSearchCriteria, FlightScheduleStatus> onSearch;
  private FlightSearchCriteria activeCriteria = FlightSearchCriteria.empty();
  private boolean suppressStatusAction;

  public FlightSchedulesPanel(BiConsumer<FlightSearchCriteria, FlightScheduleStatus> onSearch) {
    this.onSearch = Objects.requireNonNull(onSearch, "onSearch");
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

    add(buildFilterBar(), BorderLayout.NORTH);

    table.setName("schedules.table");
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setFillsViewportHeight(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.setDefaultRenderer(Object.class, new LiteralCellRenderer());
    add(new JScrollPane(table), BorderLayout.CENTER);

    refresh.setName("schedules.refresh");
    status.setName("schedules.status");
    refresh.addActionListener(event -> this.onSearch.accept(activeCriteria, selectedStatus()));

    JPanel actions = new JPanel();
    actions.add(refresh);

    JPanel footer = new JPanel(new BorderLayout(6, 6));
    footer.add(actions, BorderLayout.EAST);
    footer.add(status, BorderLayout.CENTER);
    add(footer, BorderLayout.SOUTH);

    setBusy(false);
  }

  public FlightSearchCriteria activeCriteria() {
    return activeCriteria;
  }

  public FlightScheduleStatus selectedStatus() {
    StatusFilter selected = (StatusFilter) statusSelector.getSelectedItem();
    return selected == null ? null : selected.status();
  }

  public void showSchedules(List<FlightDetails> schedules) {
    showSchedules(schedules, !activeCriteria.isEmpty() || selectedStatus() != null);
  }

  public void showSchedules(List<FlightDetails> schedules, boolean filtered) {
    Objects.requireNonNull(schedules, "schedules");
    model.setRowCount(0);
    for (FlightDetails details : schedules) {
      FlightSummary summary = details.summary();
      int booked = summary.seatCapacity() - summary.availableSeats();
      model.addRow(
          new Object[] {
            summary.flightNumber(),
            summary.airlineName() + " (" + summary.airlineCode() + ")",
            summary.originCode() + " -> " + summary.destinationCode(),
            FlightsPanel.formatLocalTime(summary.departureAtUtc(), summary.originTimeZone()),
            FlightsPanel.formatLocalTime(summary.arrivalAtUtc(), summary.destinationTimeZone()),
            FlightsPanel.formatAircraft(details.aircraftModel(), details.aircraftRegistration()),
            FlightsPanel.formatStatus(details.status()),
            booked + " / " + summary.seatCapacity()
          });
    }
    if (schedules.isEmpty()) {
      setStatus(filtered ? "No matching flights in schedule." : "No flights in schedule.");
    } else if (schedules.size() == 1) {
      setStatus(filtered ? "Showing 1 matching scheduled entry." : "Showing 1 flight in schedule.");
    } else {
      setStatus(
          filtered
              ? "Showing " + schedules.size() + " matching flights in schedule."
              : "Showing " + schedules.size() + " flights in schedule.");
    }
  }

  public void setBusy(boolean busy) {
    originField.setEnabled(!busy);
    destinationField.setEnabled(!busy);
    dateField.setEnabled(!busy);
    airlineField.setEnabled(!busy);
    statusSelector.setEnabled(!busy);
    filter.setEnabled(!busy);
    clear.setEnabled(!busy);
    refresh.setEnabled(!busy);
    table.setEnabled(!busy);
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  private JPanel buildFilterBar() {
    JPanel fields = new JPanel(new GridBagLayout());
    addFilterPair(fields, 0, 0, "Origin", originField);
    addFilterPair(fields, 2, 0, "Destination", destinationField);
    addFilterPair(fields, 0, 1, "Departure date", dateField);
    addFilterPair(fields, 2, 1, "Airline", airlineField);

    originField.addActionListener(event -> submitFilter());
    destinationField.addActionListener(event -> submitFilter());
    dateField.addActionListener(event -> submitFilter());
    airlineField.addActionListener(event -> submitFilter());

    statusSelector.setName("schedules.filter.status");
    statusSelector.setSelectedItem(StatusFilter.ALL);
    statusSelector.addActionListener(
        event -> {
          if (!suppressStatusAction) {
            onSearch.accept(activeCriteria, selectedStatus());
          }
        });

    JPanel statusControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    statusControls.add(new JLabel("Status"));
    statusControls.add(statusSelector);

    filter.setName("schedules.search");
    clear.setName("schedules.clear");
    filter.addActionListener(event -> submitFilter());
    clear.addActionListener(event -> clearFilters());

    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    buttons.add(filter);
    buttons.add(clear);

    JPanel controls = new JPanel(new BorderLayout(8, 0));
    controls.add(statusControls, BorderLayout.WEST);
    controls.add(buttons, BorderLayout.EAST);

    JPanel bar = new JPanel(new BorderLayout(8, 8));
    bar.add(fields, BorderLayout.CENTER);
    bar.add(controls, BorderLayout.SOUTH);
    return bar;
  }

  private void submitFilter() {
    final FlightSearchCriteria criteria;
    try {
      criteria =
          FlightSearchCriteria.parse(
              originField.getText(),
              destinationField.getText(),
              dateField.getText(),
              airlineField.getText());
    } catch (IllegalArgumentException exception) {
      setStatus(exception.getMessage());
      return;
    }
    activeCriteria = criteria;
    onSearch.accept(criteria, selectedStatus());
  }

  private void clearFilters() {
    originField.setText("");
    destinationField.setText("");
    dateField.setText("");
    airlineField.setText("");
    activeCriteria = FlightSearchCriteria.empty();
    suppressStatusAction = true;
    try {
      statusSelector.setSelectedItem(StatusFilter.ALL);
    } finally {
      suppressStatusAction = false;
    }
    onSearch.accept(activeCriteria, selectedStatus());
  }

  private static void addFilterPair(
      JPanel panel, int column, int row, String labelText, JTextField field) {
    GridBagConstraints labelConstraints = new GridBagConstraints();
    labelConstraints.gridx = column;
    labelConstraints.gridy = row;
    labelConstraints.anchor = GridBagConstraints.WEST;
    labelConstraints.insets = new Insets(4, column == 0 ? 0 : 12, 4, 6);
    panel.add(new JLabel(labelText), labelConstraints);

    GridBagConstraints fieldConstraints = new GridBagConstraints();
    fieldConstraints.gridx = column + 1;
    fieldConstraints.gridy = row;
    fieldConstraints.weightx = 1.0;
    fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
    fieldConstraints.insets = new Insets(4, 0, 4, 0);
    panel.add(field, fieldConstraints);
  }

  private static JTextField filterField(String name, String placeholder) {
    JTextField field = new JTextField(14);
    field.setName(name);
    field.putClientProperty("JTextField.placeholderText", placeholder);
    return field;
  }

  /** Status filter options for the flight schedule timetable. */
  public enum StatusFilter {
    ALL("All statuses", null),
    SCHEDULED("Scheduled", FlightScheduleStatus.SCHEDULED),
    CANCELLED("Cancelled", FlightScheduleStatus.CANCELLED),
    DEPARTED("Departed", FlightScheduleStatus.DEPARTED),
    COMPLETED("Completed", FlightScheduleStatus.COMPLETED);

    private final String label;
    private final FlightScheduleStatus status;

    StatusFilter(String label, FlightScheduleStatus status) {
      this.label = label;
      this.status = status;
    }

    public FlightScheduleStatus status() {
      return status;
    }

    @Override
    public String toString() {
      return label;
    }
  }

  private static final class LiteralCellRenderer extends DefaultTableCellRenderer {
    @Override
    public Component getTableCellRendererComponent(
        JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
      Component component =
          super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
      if (component instanceof JComponent jComponent) {
        jComponent.putClientProperty("html.disable", Boolean.TRUE);
      }
      return component;
    }
  }
}
