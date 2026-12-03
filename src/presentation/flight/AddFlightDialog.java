package presentation.flight;

import business.domain.access.AccessFailure;
import business.domain.flight.AircraftOption;
import business.domain.flight.AirlineOption;
import business.domain.flight.FlightCreateCommand;
import business.domain.flight.FlightReferenceData;
import business.domain.flight.RouteOption;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Currency;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** Modal dialog for adding a new scheduled flight using active reference data. */
public final class AddFlightDialog extends JDialog {
  private static final DateTimeFormatter LOCAL_DATE_TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
  private static final Color ERROR_COLOR = new Color(180, 35, 24);

  private final JComboBox<AirlineOption> airlineBox;
  private final JComboBox<RouteOption> routeBox;
  private final JComboBox<AircraftOption> aircraftBox;
  private final JTextField flightNumberField = textField("add-flight.flight-number", "e.g. AC205");
  private final JTextField departureField =
      textField("add-flight.departure", "YYYY-MM-DD HH:MM (e.g. 2026-12-20 09:00)");
  private final JTextField arrivalField =
      textField("add-flight.arrival", "YYYY-MM-DD HH:MM (e.g. 2026-12-20 17:00)");
  private final JTextField seatCapacityField = textField("add-flight.seat-capacity", "e.g. 180");
  private final JTextField fareField = textField("add-flight.fare", "e.g. 498.00");
  private final JTextField currencyField = textField("add-flight.currency", "e.g. CAD, USD");
  private final JLabel departureLabel = new JLabel("Departure (Local)");
  private final JLabel arrivalLabel = new JLabel("Arrival (Local)");
  private final JLabel capacityHint = new JLabel(" ");
  private final JLabel errorLabel = new JLabel(" ");
  private FlightCreateCommand result;

  private AddFlightDialog(Frame owner, FlightReferenceData referenceData) {
    super(owner, "Add Flight", true);
    Objects.requireNonNull(referenceData, "referenceData");

    airlineBox = new JComboBox<>(referenceData.activeAirlines().toArray(AirlineOption[]::new));
    routeBox = new JComboBox<>(referenceData.activeRoutes().toArray(RouteOption[]::new));
    aircraftBox = new JComboBox<>(referenceData.activeAircraft().toArray(AircraftOption[]::new));

    airlineBox.setName("add-flight.airline");
    routeBox.setName("add-flight.route");
    aircraftBox.setName("add-flight.aircraft");
    airlineBox.setRenderer(new LiteralRenderer<>(AddFlightDialog::formatAirline));
    routeBox.setRenderer(new LiteralRenderer<>(AddFlightDialog::formatRoute));
    aircraftBox.setRenderer(new LiteralRenderer<>(AddFlightDialog::formatAircraft));

    currencyField.setText("USD");
    errorLabel.setName("add-flight.error");
    errorLabel.setForeground(ERROR_COLOR);
    errorLabel.putClientProperty("html.disable", Boolean.TRUE);
    capacityHint.putClientProperty("html.disable", Boolean.TRUE);

    routeBox.addActionListener(event -> updateZoneLabels());
    aircraftBox.addActionListener(event -> updateCapacityHint(false));
    updateZoneLabels();
    updateCapacityHint(true);

    JPanel form = new JPanel(new GridBagLayout());
    form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
    addRow(form, 0, new JLabel("Airline"), airlineBox);
    addRow(form, 1, new JLabel("Route"), routeBox);
    addRow(form, 2, new JLabel("Aircraft"), aircraftBox);
    addRow(form, 3, new JLabel("Flight number"), flightNumberField);
    addRow(form, 4, departureLabel, departureField);
    addRow(form, 5, arrivalLabel, arrivalField);
    addRow(form, 6, new JLabel("Seat capacity"), seatCapacityField);
    addRow(form, 7, new JLabel(" "), capacityHint);
    addRow(form, 8, new JLabel("Fare"), fareField);
    addRow(form, 9, new JLabel("Currency"), currencyField);

    JButton submit = new JButton("Create flight");
    submit.setName("add-flight.submit");
    submit.addActionListener(event -> onSubmit());

    JButton cancel = new JButton("Cancel");
    cancel.setName("add-flight.cancel");
    cancel.addActionListener(
        event -> {
          result = null;
          dispose();
        });

    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    buttons.add(cancel);
    buttons.add(submit);

    JPanel footer = new JPanel(new BorderLayout(8, 6));
    footer.setBorder(BorderFactory.createEmptyBorder(0, 12, 12, 12));
    footer.add(errorLabel, BorderLayout.CENTER);
    footer.add(buttons, BorderLayout.SOUTH);

    setLayout(new BorderLayout(8, 8));
    add(form, BorderLayout.CENTER);
    add(footer, BorderLayout.SOUTH);
    getRootPane().setDefaultButton(submit);
    pack();
    setMinimumSize(getSize());
    setLocationRelativeTo(owner);
  }

  public static Optional<FlightCreateCommand> show(Frame owner, FlightReferenceData referenceData) {
    AddFlightDialog dialog = new AddFlightDialog(owner, referenceData);
    dialog.setVisible(true);
    return Optional.ofNullable(dialog.result);
  }

  static FlightCreateCommand parseCommand(
      AirlineOption airline,
      RouteOption route,
      AircraftOption aircraft,
      String flightNumberText,
      String departureLocalText,
      String arrivalLocalText,
      String seatCapacityText,
      String fareText,
      String currencyText) {
    if (airline == null) {
      throw validation("airline", "Select an active airline.");
    }
    if (route == null) {
      throw validation("route", "Select an active route.");
    }
    if (aircraft == null) {
      throw validation("aircraft", "Select an active aircraft.");
    }
    Instant departureUtc =
        parseLocalDateTime(departureLocalText, route.originTimeZone(), "departure", "Departure");
    Instant arrivalUtc =
        parseLocalDateTime(arrivalLocalText, route.destinationTimeZone(), "arrival", "Arrival");
    int seatCapacity = parseSeatCapacity(seatCapacityText, aircraft.capacity());
    String currency = normalizeCurrencyForParsing(currencyText);
    long fareMinor = parseFareMinor(fareText, currency);

    return new FlightCreateCommand(
        flightNumberText,
        airline.airlineId(),
        route.routeId(),
        aircraft.aircraftId(),
        seatCapacity,
        departureUtc,
        arrivalUtc,
        fareMinor,
        currency);
  }

  private void onSubmit() {
    try {
      result =
          parseCommand(
              (AirlineOption) airlineBox.getSelectedItem(),
              (RouteOption) routeBox.getSelectedItem(),
              (AircraftOption) aircraftBox.getSelectedItem(),
              flightNumberField.getText(),
              departureField.getText(),
              arrivalField.getText(),
              seatCapacityField.getText(),
              fareField.getText(),
              currencyField.getText());
      dispose();
    } catch (AccessFailure failure) {
      errorLabel.setText(failure.getMessage());
    }
  }

  private void updateZoneLabels() {
    RouteOption route = (RouteOption) routeBox.getSelectedItem();
    if (route == null) {
      departureLabel.setText("Departure (Local)");
      arrivalLabel.setText("Arrival (Local)");
    } else {
      departureLabel.setText(
          "Departure (" + route.originCode() + " - " + route.originTimeZone() + ")");
      arrivalLabel.setText(
          "Arrival (" + route.destinationCode() + " - " + route.destinationTimeZone() + ")");
    }
  }

  private void updateCapacityHint(boolean prefillCapacity) {
    AircraftOption aircraft = (AircraftOption) aircraftBox.getSelectedItem();
    if (aircraft == null) {
      capacityHint.setText(" ");
    } else {
      capacityHint.setText("Maximum for selected aircraft: " + aircraft.capacity() + " seats");
      if (prefillCapacity && seatCapacityField.getText().isBlank()) {
        seatCapacityField.setText(Integer.toString(aircraft.capacity()));
      }
    }
  }

  private static Instant parseLocalDateTime(
      String text, ZoneId zoneId, String field, String label) {
    if (text == null || text.trim().isEmpty()) {
      throw validation(
          field, label + " date and time are required (YYYY-MM-DD HH:MM, e.g. 2026-12-20 09:00).");
    }
    try {
      LocalDateTime localDateTime = LocalDateTime.parse(text.trim(), LOCAL_DATE_TIME_FORMAT);
      return localDateTime.atZone(zoneId).toInstant();
    } catch (DateTimeParseException exception) {
      throw validation(
          field, label + " must use YYYY-MM-DD HH:MM (for example, 2026-12-20 09:00).");
    }
  }

  private static int parseSeatCapacity(String text, int maxCapacity) {
    if (text == null || text.trim().isEmpty()) {
      throw validation("seatCapacity", "Seat capacity is required.");
    }
    final int parsed;
    try {
      parsed = Integer.parseInt(text.trim());
    } catch (NumberFormatException exception) {
      throw validation("seatCapacity", "Seat capacity must be a positive whole number.");
    }
    if (parsed <= 0) {
      throw validation("seatCapacity", "Seat capacity must be a positive whole number.");
    }
    if (parsed > maxCapacity) {
      throw validation(
          "seatCapacity",
          "Seat capacity cannot exceed the selected aircraft capacity (" + maxCapacity + ").");
    }
    return parsed;
  }

  private static String normalizeCurrencyForParsing(String currencyText) {
    if (currencyText == null) {
      throw validation("fareCurrency", "Currency must be a 3-letter ISO code (for example, CAD).");
    }
    String normalized = currencyText.trim().toUpperCase(Locale.ROOT);
    if (normalized.length() != 3 || !normalized.chars().allMatch(c -> c >= 'A' && c <= 'Z')) {
      throw validation("fareCurrency", "Currency must be a 3-letter ISO code (for example, CAD).");
    }
    return normalized;
  }

  static long parseFareMinor(String fareText, String currencyCode) {
    if (fareText == null || fareText.trim().isEmpty()) {
      throw validation("fare", "Fare is required.");
    }
    int fractionDigits;
    try {
      fractionDigits = Math.max(0, Currency.getInstance(currencyCode).getDefaultFractionDigits());
    } catch (IllegalArgumentException ignored) {
      fractionDigits = 2;
    }
    final BigDecimal amount;
    try {
      amount = new BigDecimal(fareText.trim());
    } catch (NumberFormatException exception) {
      throw validation("fare", "Enter a valid non-negative fare amount (for example, 498.00).");
    }
    if (amount.signum() < 0) {
      throw validation("fare", "Fare must be zero or greater.");
    }
    if (amount.stripTrailingZeros().scale() > fractionDigits) {
      if (fractionDigits == 0) {
        throw validation("fare", "Fare for " + currencyCode + " must be a whole number.");
      }
      throw validation(
          "fare",
          "Fare for " + currencyCode + " may have at most " + fractionDigits + " decimal places.");
    }
    try {
      return amount.movePointRight(fractionDigits).longValueExact();
    } catch (ArithmeticException exception) {
      throw validation("fare", "Fare amount is too large.");
    }
  }

  private static String formatAirline(AirlineOption airline) {
    return airline.name() + " (" + airline.airlineCode() + ")";
  }

  private static String formatRoute(RouteOption route) {
    return route.originCode() + " -> " + route.destinationCode();
  }

  private static String formatAircraft(AircraftOption aircraft) {
    return FlightsPanel.formatAircraft(aircraft.model(), aircraft.registrationCode())
        + " - "
        + aircraft.capacity()
        + " seats";
  }

  private static void addRow(JPanel panel, int row, JLabel label, Component field) {
    GridBagConstraints labelConstraints = new GridBagConstraints();
    labelConstraints.gridx = 0;
    labelConstraints.gridy = row;
    labelConstraints.anchor = GridBagConstraints.WEST;
    labelConstraints.insets = new Insets(4, 0, 4, 10);
    panel.add(label, labelConstraints);

    GridBagConstraints fieldConstraints = new GridBagConstraints();
    fieldConstraints.gridx = 1;
    fieldConstraints.gridy = row;
    fieldConstraints.weightx = 1.0;
    fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
    fieldConstraints.insets = new Insets(4, 0, 4, 0);
    panel.add(field, fieldConstraints);
  }

  private static JTextField textField(String name, String placeholder) {
    JTextField field = new JTextField(22);
    field.setName(name);
    field.putClientProperty("JTextField.placeholderText", placeholder);
    return field;
  }

  private static AccessFailure validation(String field, String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, field, message);
  }

  private static final class LiteralRenderer<T> extends DefaultListCellRenderer {
    private final java.util.function.Function<T, String> formatter;

    LiteralRenderer(java.util.function.Function<T, String> formatter) {
      this.formatter = formatter;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Component getListCellRendererComponent(
        JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
      String text = value == null ? "" : formatter.apply((T) value);
      Component component =
          super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus);
      if (component instanceof JComponent jComponent) {
        jComponent.putClientProperty("html.disable", Boolean.TRUE);
      }
      return component;
    }
  }
}
