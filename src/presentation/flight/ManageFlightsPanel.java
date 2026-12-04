package presentation.flight;

import business.domain.flight.FlightDetails;
import business.domain.flight.FlightSummary;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** Administrator-only flight management table and actions. */
public final class ManageFlightsPanel extends JPanel {
  private static final String[] COLUMNS = {
    "Flight",
    "Airline",
    "Route",
    "Departure (Local)",
    "Arrival (Local)",
    "Aircraft",
    "Fare",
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
  private final JTable table = new JTable(model);
  private final JButton addFlight = new JButton("Add flight");
  private final JButton editFlight = new JButton("Edit / Reschedule");
  private final JButton removeFlight = new JButton("Remove outdated flight");
  private final JButton refresh = new JButton("Refresh flights");
  private final JLabel status = new JLabel(" ");
  private final Runnable onReload;
  private final Runnable onAddFlight;
  private final LongConsumer onEditFlight;
  private final Consumer<FlightDetails> onRemoveFlight;
  private final List<FlightDetails> displayedFlights = new ArrayList<>();
  private boolean busy;

  public ManageFlightsPanel(
      Runnable onReload,
      Runnable onAddFlight,
      LongConsumer onEditFlight,
      Consumer<FlightDetails> onRemoveFlight) {
    this.onReload = Objects.requireNonNull(onReload, "onReload");
    this.onAddFlight = Objects.requireNonNull(onAddFlight, "onAddFlight");
    this.onEditFlight = Objects.requireNonNull(onEditFlight, "onEditFlight");
    this.onRemoveFlight = Objects.requireNonNull(onRemoveFlight, "onRemoveFlight");
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

    table.setName("manage-flights.table");
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setFillsViewportHeight(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.setDefaultRenderer(Object.class, new LiteralCellRenderer());
    table
        .getSelectionModel()
        .addListSelectionListener(
            event -> {
              if (!event.getValueIsAdjusting()) {
                updateActionStates();
              }
            });
    add(new JScrollPane(table), BorderLayout.CENTER);

    addFlight.setName("manage-flights.add");
    editFlight.setName("manage-flights.edit");
    removeFlight.setName("manage-flights.remove");
    refresh.setName("manage-flights.refresh");
    status.setName("manage-flights.status");
    addFlight.addActionListener(event -> this.onAddFlight.run());
    editFlight.addActionListener(event -> triggerEditSelected());
    removeFlight.addActionListener(event -> triggerRemoveSelected());
    refresh.addActionListener(event -> this.onReload.run());

    JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    actions.add(addFlight);
    actions.add(editFlight);
    actions.add(removeFlight);
    actions.add(refresh);

    JPanel footer = new JPanel(new BorderLayout(6, 6));
    footer.add(actions, BorderLayout.EAST);
    footer.add(status, BorderLayout.CENTER);
    add(footer, BorderLayout.SOUTH);

    setBusy(false);
  }

  public void showFlights(List<FlightDetails> flights) {
    Objects.requireNonNull(flights, "flights");
    displayedFlights.clear();
    displayedFlights.addAll(flights);
    model.setRowCount(0);
    for (FlightDetails details : flights) {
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
            FlightsPanel.formatFare(summary.fareMinor(), summary.fareCurrency()),
            FlightsPanel.formatStatus(details.status()),
            booked + " / " + summary.seatCapacity()
          });
    }
    table.clearSelection();
    updateActionStates();
    if (flights.isEmpty()) {
      setStatus("No flights in the system.");
    } else if (flights.size() == 1) {
      setStatus("Showing 1 flight.");
    } else {
      setStatus("Showing " + flights.size() + " flights.");
    }
  }

  public void setBusy(boolean busy) {
    this.busy = busy;
    addFlight.setEnabled(!busy);
    refresh.setEnabled(!busy);
    table.setEnabled(!busy);
    updateActionStates();
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  private void triggerEditSelected() {
    FlightDetails selected = selectedFlight();
    if (selected != null && !busy) {
      onEditFlight.accept(selected.summary().flightId());
    }
  }

  private void triggerRemoveSelected() {
    FlightDetails selected = selectedFlight();
    if (selected != null && !busy) {
      onRemoveFlight.accept(selected);
    }
  }

  private FlightDetails selectedFlight() {
    int row = table.getSelectedRow();
    return row < 0 || row >= displayedFlights.size() ? null : displayedFlights.get(row);
  }

  private void updateActionStates() {
    boolean hasSelection = !busy && selectedFlight() != null;
    editFlight.setEnabled(hasSelection);
    removeFlight.setEnabled(hasSelection);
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
