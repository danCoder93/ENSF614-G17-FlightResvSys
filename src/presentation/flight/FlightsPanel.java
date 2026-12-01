package presentation.flight;

import business.domain.flight.DepartureTimeSortStrategy;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSortStrategy;
import business.domain.flight.FlightSummary;
import business.domain.flight.PriceSortStrategy;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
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

/** Flight search, sorting, and read-only results table for authorized users. */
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
  private final JTextField originField =
      filterField("flights.filter.origin", "Code or airport (e.g. YVR)");
  private final JTextField destinationField =
      filterField("flights.filter.destination", "Code or airport (e.g. YYZ)");
  private final JTextField dateField =
      filterField("flights.filter.date", "YYYY-MM-DD (e.g. 2026-12-15)");
  private final JTextField airlineField =
      filterField("flights.filter.airline", "Code or name (e.g. AC)");
  private final JComboBox<SortOption> sortSelector = new JComboBox<>(SortOption.values());
  private final JButton search = new JButton("Search");
  private final JButton clear = new JButton("Clear");
  private final JTable table = new JTable(model);
  private final JButton refresh = new JButton("Refresh flights");
  private final JLabel status = new JLabel(" ");
  private final BiConsumer<FlightSearchCriteria, FlightSortStrategy> onSearch;
  private FlightSearchCriteria activeCriteria = FlightSearchCriteria.empty();
  private boolean suppressSortAction;

  public FlightsPanel(BiConsumer<FlightSearchCriteria, FlightSortStrategy> onSearch) {
    this.onSearch = Objects.requireNonNull(onSearch, "onSearch");
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

    add(buildFilterBar(), BorderLayout.NORTH);

    table.setName("flights.table");
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setFillsViewportHeight(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.setDefaultRenderer(Object.class, new LiteralCellRenderer());
    add(new JScrollPane(table), BorderLayout.CENTER);

    refresh.setName("flights.refresh");
    status.setName("flights.status");
    refresh.addActionListener(
        event -> this.onSearch.accept(activeCriteria, selectedSortStrategy()));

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

  public FlightSortStrategy selectedSortStrategy() {
    SortOption selected = (SortOption) sortSelector.getSelectedItem();
    return selected == null ? SortOption.DEPARTURE_TIME.strategy() : selected.strategy();
  }

  public void showFlights(List<FlightSummary> flights) {
    showFlights(flights, !activeCriteria.isEmpty());
  }

  public void showFlights(List<FlightSummary> flights, boolean filtered) {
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
      setStatus(filtered ? "No matching flights." : "No scheduled flights available.");
    } else if (flights.size() == 1) {
      setStatus(filtered ? "Showing 1 matching flight." : "Showing 1 scheduled flight.");
    } else {
      setStatus(
          filtered
              ? "Showing " + flights.size() + " matching flights."
              : "Showing " + flights.size() + " scheduled flights.");
    }
  }

  public void setBusy(boolean busy) {
    originField.setEnabled(!busy);
    destinationField.setEnabled(!busy);
    dateField.setEnabled(!busy);
    airlineField.setEnabled(!busy);
    sortSelector.setEnabled(!busy);
    search.setEnabled(!busy);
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

    originField.addActionListener(event -> submitSearch());
    destinationField.addActionListener(event -> submitSearch());
    dateField.addActionListener(event -> submitSearch());
    airlineField.addActionListener(event -> submitSearch());

    sortSelector.setName("flights.sort");
    sortSelector.setSelectedItem(SortOption.DEPARTURE_TIME);
    sortSelector.addActionListener(
        event -> {
          if (!suppressSortAction) {
            onSearch.accept(activeCriteria, selectedSortStrategy());
          }
        });

    JPanel sortControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
    sortControls.add(new JLabel("Sort by"));
    sortControls.add(sortSelector);

    search.setName("flights.search");
    clear.setName("flights.clear");
    search.addActionListener(event -> submitSearch());
    clear.addActionListener(event -> clearFilters());

    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    buttons.add(search);
    buttons.add(clear);

    JPanel controls = new JPanel(new BorderLayout(8, 0));
    controls.add(sortControls, BorderLayout.WEST);
    controls.add(buttons, BorderLayout.EAST);

    JPanel bar = new JPanel(new BorderLayout(8, 8));
    bar.add(fields, BorderLayout.CENTER);
    bar.add(controls, BorderLayout.SOUTH);
    return bar;
  }

  private void submitSearch() {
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
    onSearch.accept(criteria, selectedSortStrategy());
  }

  private void clearFilters() {
    originField.setText("");
    destinationField.setText("");
    dateField.setText("");
    airlineField.setText("");
    activeCriteria = FlightSearchCriteria.empty();
    suppressSortAction = true;
    try {
      sortSelector.setSelectedItem(SortOption.DEPARTURE_TIME);
    } finally {
      suppressSortAction = false;
    }
    onSearch.accept(activeCriteria, selectedSortStrategy());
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

  /** User-selectable sort options backed by concrete FlightSortStrategy implementations. */
  public enum SortOption {
    DEPARTURE_TIME("Departure time", new DepartureTimeSortStrategy()),
    PRICE("Price", new PriceSortStrategy());

    private final String label;
    private final FlightSortStrategy strategy;

    SortOption(String label, FlightSortStrategy strategy) {
      this.label = label;
      this.strategy = strategy;
    }

    public FlightSortStrategy strategy() {
      return strategy;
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
