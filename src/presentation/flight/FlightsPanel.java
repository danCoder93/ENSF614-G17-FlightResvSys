package presentation.flight;

import business.domain.flight.FlightSummary;
import java.awt.BorderLayout;
import java.awt.Component;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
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

/** Read-only table of scheduled flights for authorized users. */
public final class FlightsPanel extends JPanel {
  private static final DateTimeFormatter LOCAL_TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.ROOT);
  private static final String[] COLUMNS = {
    "Flight", "Airline", "Route", "Departure (Local)", "Arrival (Local)", "Fare", "Seats Left"
  };

  private final DefaultTableModel model =
      new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
          return false;
        }
      };
  private final JTable table = new JTable(model);
  private final JButton refresh = new JButton("Refresh flights");
  private final JLabel status = new JLabel(" ");
  private final Runnable onReload;

  public FlightsPanel(Runnable onReload) {
    this.onReload = Objects.requireNonNull(onReload, "onReload");
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

    table.setName("flights.table");
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setFillsViewportHeight(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.setDefaultRenderer(Object.class, new LiteralCellRenderer());
    add(new JScrollPane(table), BorderLayout.CENTER);

    refresh.setName("flights.refresh");
    status.setName("flights.status");
    refresh.addActionListener(event -> this.onReload.run());

    JPanel actions = new JPanel();
    actions.add(refresh);

    JPanel footer = new JPanel(new BorderLayout(6, 6));
    footer.add(actions, BorderLayout.EAST);
    footer.add(status, BorderLayout.CENTER);
    add(footer, BorderLayout.SOUTH);

    setBusy(false);
  }

  public void showFlights(List<FlightSummary> flights) {
    Objects.requireNonNull(flights, "flights");
    model.setRowCount(0);
    for (FlightSummary flight : flights) {
      model.addRow(
          new Object[] {
            flight.flightNumber(),
            flight.airlineName() + " (" + flight.airlineCode() + ")",
            flight.originCode() + " -> " + flight.destinationCode(),
            formatLocalTime(flight.departureAtUtc(), flight.originTimeZone()),
            formatLocalTime(flight.arrivalAtUtc(), flight.destinationTimeZone()),
            formatFare(flight.fareMinor(), flight.fareCurrency()),
            flight.availableSeats() + " / " + flight.seatCapacity()
          });
    }
    if (flights.isEmpty()) {
      setStatus("No scheduled flights available.");
    } else if (flights.size() == 1) {
      setStatus("Showing 1 scheduled flight.");
    } else {
      setStatus("Showing " + flights.size() + " scheduled flights.");
    }
  }

  public void setBusy(boolean busy) {
    refresh.setEnabled(!busy);
    table.setEnabled(!busy);
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  static String formatLocalTime(Instant utcInstant, ZoneId zoneId) {
    return LOCAL_TIME_FORMAT.format(utcInstant.atZone(zoneId));
  }

  static String formatFare(long fareMinor, String currencyCode) {
    int fractionDigits;
    try {
      fractionDigits = Math.max(0, Currency.getInstance(currencyCode).getDefaultFractionDigits());
    } catch (IllegalArgumentException ignored) {
      fractionDigits = 2;
    }
    BigDecimal amount = BigDecimal.valueOf(fareMinor, fractionDigits);
    return currencyCode + " " + amount.toPlainString();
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
