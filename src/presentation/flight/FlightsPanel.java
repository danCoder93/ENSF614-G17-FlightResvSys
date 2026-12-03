package presentation.flight;

import business.domain.flight.DepartureTimeSortStrategy;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSortStrategy;
import business.domain.flight.FlightSummary;
import business.domain.flight.PriceSortStrategy;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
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

/** Flight search, sorting, details view, and seat-availability check for authorized users. */
public final class FlightsPanel extends JPanel {
  private static final DateTimeFormatter LOCAL_TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.ROOT);
  private static final String[] COLUMNS = {
    "Flight", "Airline", "Route", "Departure (Local)", "Arrival (Local)", "Fare", "Seats Left"
  };
  private static final String EMPTY_DETAIL = "-";
  private static final String SELECT_PROMPT =
      "Select a flight above to view full details and check seat availability.";
  private static final Color AVAILABLE_COLOR = new Color(22, 115, 58);
  private static final Color WARNING_COLOR = new Color(180, 35, 24);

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
  private final JLabel detailFlight = detailValueLabel("flights.detail.flight");
  private final JLabel detailStatus = detailValueLabel("flights.detail.status");
  private final JLabel detailDeparture = detailValueLabel("flights.detail.departure");
  private final JLabel detailArrival = detailValueLabel("flights.detail.arrival");
  private final JLabel detailAircraft = detailValueLabel("flights.detail.aircraft");
  private final JLabel detailDuration = detailValueLabel("flights.detail.duration");
  private final JLabel detailFare = detailValueLabel("flights.detail.fare");
  private final JLabel detailSeats = detailValueLabel("flights.detail.seats");
  private final JLabel detailAvailability = detailValueLabel("flights.detail.availability");
  private final Color defaultLabelColor = detailAvailability.getForeground();
  private final JButton book = new JButton("Book selected flight");
  private final Consumer<FlightSummary> onBook;
  private FlightDetails selectedDetails;
  private boolean busy;
  private final JButton refresh = new JButton("Refresh flights");
  private final JLabel status = new JLabel(" ");
  private final BiConsumer<FlightSearchCriteria, FlightSortStrategy> onSearch;
  private final LongConsumer onSelectFlight;
  private final List<FlightSummary> displayedFlights = new ArrayList<>();
  private FlightSearchCriteria activeCriteria = FlightSearchCriteria.empty();
  private boolean suppressSortAction;
  private boolean suppressSelectionAction;

  public FlightsPanel(
      BiConsumer<FlightSearchCriteria, FlightSortStrategy> onSearch, LongConsumer onSelectFlight) {
    this(onSearch, onSelectFlight, null);
  }

  /** Optional booking callback is supplied only for customers. */
  public FlightsPanel(
      BiConsumer<FlightSearchCriteria, FlightSortStrategy> onSearch,
      LongConsumer onSelectFlight,
      Consumer<FlightSummary> onBook) {
    this.onBook = onBook;
    this.onSearch = Objects.requireNonNull(onSearch, "onSearch");
    this.onSelectFlight = Objects.requireNonNull(onSelectFlight, "onSelectFlight");
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

    add(buildFilterBar(), BorderLayout.NORTH);

    table.setName("flights.table");
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setFillsViewportHeight(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.setDefaultRenderer(Object.class, new LiteralCellRenderer());
    table
        .getSelectionModel()
        .addListSelectionListener(
            event -> {
              if (!event.getValueIsAdjusting() && !suppressSelectionAction) {
                clearFlightDetails();
                int selectedRow = table.getSelectedRow();
                if (selectedRow >= 0 && selectedRow < displayedFlights.size()) {
                  this.onSelectFlight.accept(displayedFlights.get(selectedRow).flightId());
                }
              }
            });

    JPanel center = new JPanel(new BorderLayout(0, 10));
    center.add(new JScrollPane(table), BorderLayout.CENTER);
    center.add(buildDetailsPanel(), BorderLayout.SOUTH);
    add(center, BorderLayout.CENTER);

    refresh.setName("flights.refresh");
    status.setName("flights.status");
    refresh.addActionListener(
        event -> this.onSearch.accept(activeCriteria, selectedSortStrategy()));

    JPanel actions = new JPanel();
    actions.add(refresh);
    if (onBook != null) {
      book.setName("flights.book");
      actions.add(book);
      book.addActionListener(
          event -> {
            if (book.isEnabled()) {
              onBook.accept(selectedDetails.summary());
            }
          });
    }

    JPanel footer = new JPanel(new BorderLayout(6, 6));
    footer.add(actions, BorderLayout.EAST);
    footer.add(status, BorderLayout.CENTER);
    add(footer, BorderLayout.SOUTH);

    clearFlightDetails();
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
    suppressSelectionAction = true;
    try {
      displayedFlights.clear();
      displayedFlights.addAll(flights);
      model.setRowCount(0);
      for (FlightSummary flight : flights) {
        model.addRow(toTableRow(flight));
      }
      table.clearSelection();
    } finally {
      suppressSelectionAction = false;
    }
    clearFlightDetails();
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

  public void showFlightDetails(FlightDetails details) {
    Objects.requireNonNull(details, "details");
    FlightSummary summary = details.summary();
    // Ignore a stale detail response if the selected row has changed.
    FlightSummary selected = selectedFlight();
    if (selected != null && selected.flightId() != summary.flightId()) {
      return;
    }
    selectedDetails = details;
    refreshDisplayedRow(summary);
    updateBookButton();

    detailFlight.setText(
        summary.flightNumber()
            + " - "
            + summary.airlineName()
            + " ("
            + summary.airlineCode()
            + ")");
    detailStatus.setText(formatStatus(details.status()));
    detailDeparture.setText(
        summary.originCode()
            + " ("
            + summary.originName()
            + ") - "
            + formatLocalTime(summary.departureAtUtc(), summary.originTimeZone()));
    detailArrival.setText(
        summary.destinationCode()
            + " ("
            + summary.destinationName()
            + ") - "
            + formatLocalTime(summary.arrivalAtUtc(), summary.destinationTimeZone()));
    detailAircraft.setText(formatAircraft(details.aircraftModel(), details.aircraftRegistration()));
    detailDuration.setText(formatDuration(details.duration(), details.routeDistanceMeters()));
    detailFare.setText(formatFare(summary.fareMinor(), summary.fareCurrency()));
    detailSeats.setText(summary.availableSeats() + " / " + summary.seatCapacity() + " available");

    if (details.isBookable()) {
      detailAvailability.setForeground(AVAILABLE_COLOR);
      detailAvailability.setText(
          "Seats available (" + summary.availableSeats() + " left). Ready to proceed to booking.");
      setStatus("Flight " + summary.flightNumber() + " selected.");
    } else if (!details.hasAvailableSeats()) {
      detailAvailability.setForeground(WARNING_COLOR);
      detailAvailability.setText(
          "Warning: This flight is full (0 seats available). Please select another flight.");
      setStatus("Flight " + summary.flightNumber() + " is full. Please select another flight.");
    } else {
      detailAvailability.setForeground(WARNING_COLOR);
      detailAvailability.setText(
          "This flight is "
              + formatStatus(details.status()).toLowerCase(Locale.ROOT)
              + " and cannot be booked. Please select another flight.");
      setStatus(
          "Flight "
              + summary.flightNumber()
              + " is "
              + formatStatus(details.status()).toLowerCase(Locale.ROOT)
              + ".");
    }
  }

  public void showFlightUnavailable() {
    clearFlightDetails();
    setStatus("Selected flight is no longer available. Refresh the list.");
  }

  public void setBusy(boolean busy) {
    this.busy = busy;
    updateBookButton();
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

  private FlightSummary selectedFlight() {
    int row = table.getSelectedRow();
    return row < 0 || row >= displayedFlights.size() ? null : displayedFlights.get(row);
  }

  // Do not enable booking until Package B has checked the selected flight details.
  private void updateBookButton() {
    FlightSummary flight = selectedFlight();
    book.setEnabled(
        onBook != null
            && !busy
            && flight != null
            && selectedDetails != null
            && selectedDetails.summary().flightId() == flight.flightId()
            && selectedDetails.isBookable());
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

  private JPanel buildDetailsPanel() {
    JPanel panel = new JPanel(new GridBagLayout());
    panel.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createTitledBorder("Flight Details"),
            BorderFactory.createEmptyBorder(4, 8, 6, 8)));

    addDetailPair(panel, 0, 0, "Flight:", detailFlight);
    addDetailPair(panel, 2, 0, "Status:", detailStatus);
    addDetailPair(panel, 0, 1, "Departure:", detailDeparture);
    addDetailPair(panel, 2, 1, "Arrival:", detailArrival);
    addDetailPair(panel, 0, 2, "Aircraft:", detailAircraft);
    addDetailPair(panel, 2, 2, "Duration:", detailDuration);
    addDetailPair(panel, 0, 3, "Fare:", detailFare);
    addDetailPair(panel, 2, 3, "Seats:", detailSeats);

    detailAvailability.setFont(detailAvailability.getFont().deriveFont(Font.BOLD));
    GridBagConstraints bannerConstraints = new GridBagConstraints();
    bannerConstraints.gridx = 0;
    bannerConstraints.gridy = 4;
    bannerConstraints.gridwidth = 4;
    bannerConstraints.weightx = 1.0;
    bannerConstraints.anchor = GridBagConstraints.WEST;
    bannerConstraints.fill = GridBagConstraints.HORIZONTAL;
    bannerConstraints.insets = new Insets(8, 0, 2, 0);
    panel.add(detailAvailability, bannerConstraints);

    return panel;
  }

  private void clearFlightDetails() {
    selectedDetails = null;
    updateBookButton();
    detailFlight.setText(EMPTY_DETAIL);
    detailStatus.setText(EMPTY_DETAIL);
    detailDeparture.setText(EMPTY_DETAIL);
    detailArrival.setText(EMPTY_DETAIL);
    detailAircraft.setText(EMPTY_DETAIL);
    detailDuration.setText(EMPTY_DETAIL);
    detailFare.setText(EMPTY_DETAIL);
    detailSeats.setText(EMPTY_DETAIL);
    detailAvailability.setForeground(defaultLabelColor);
    detailAvailability.setText(SELECT_PROMPT);
  }

  private void refreshDisplayedRow(FlightSummary summary) {
    for (int index = 0; index < displayedFlights.size(); index++) {
      if (displayedFlights.get(index).flightId() == summary.flightId()) {
        displayedFlights.set(index, summary);
        Object[] updated = toTableRow(summary);
        for (int col = 0; col < updated.length; col++) {
          model.setValueAt(updated[col], index, col);
        }
        break;
      }
    }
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

  private static Object[] toTableRow(FlightSummary flight) {
    return new Object[] {
      flight.flightNumber(),
      flight.airlineName() + " (" + flight.airlineCode() + ")",
      flight.originCode() + " -> " + flight.destinationCode(),
      formatLocalTime(flight.departureAtUtc(), flight.originTimeZone()),
      formatLocalTime(flight.arrivalAtUtc(), flight.destinationTimeZone()),
      formatFare(flight.fareMinor(), flight.fareCurrency()),
      flight.availableSeats() + " / " + flight.seatCapacity()
    };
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

  private static void addDetailPair(
      JPanel panel, int column, int row, String labelText, JLabel valueLabel) {
    GridBagConstraints labelConstraints = new GridBagConstraints();
    labelConstraints.gridx = column;
    labelConstraints.gridy = row;
    labelConstraints.anchor = GridBagConstraints.WEST;
    labelConstraints.insets = new Insets(2, column == 0 ? 0 : 16, 2, 6);
    JLabel heading = new JLabel(labelText);
    heading.setFont(heading.getFont().deriveFont(Font.BOLD));
    panel.add(heading, labelConstraints);

    GridBagConstraints valueConstraints = new GridBagConstraints();
    valueConstraints.gridx = column + 1;
    valueConstraints.gridy = row;
    valueConstraints.weightx = 1.0;
    valueConstraints.anchor = GridBagConstraints.WEST;
    valueConstraints.fill = GridBagConstraints.HORIZONTAL;
    valueConstraints.insets = new Insets(2, 0, 2, 0);
    panel.add(valueLabel, valueConstraints);
  }

  private static JLabel detailValueLabel(String name) {
    JLabel label = new JLabel(EMPTY_DETAIL);
    label.setName(name);
    label.putClientProperty("html.disable", Boolean.TRUE);
    return label;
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

  static String formatAircraft(String model, String registration) {
    return registration == null ? model : model + " (" + registration + ")";
  }

  static String formatDuration(Duration duration, Long distanceMeters) {
    long totalMinutes = duration.toMinutes();
    long hours = totalMinutes / 60;
    long minutes = totalMinutes % 60;
    String formattedTime = String.format(Locale.ROOT, "%dh %02dm", hours, minutes);
    if (distanceMeters == null) {
      return formattedTime;
    }
    long kilometers = Math.round(distanceMeters / 1000.0);
    return String.format(Locale.ROOT, "%s (%,d km)", formattedTime, kilometers);
  }

  static String formatStatus(FlightScheduleStatus status) {
    return switch (status) {
      case SCHEDULED -> "Scheduled";
      case CANCELLED -> "Cancelled";
      case DEPARTED -> "Departed";
      case COMPLETED -> "Completed";
    };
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
