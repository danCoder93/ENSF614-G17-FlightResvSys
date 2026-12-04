package presentation.flight;

import business.domain.access.AccessFailure;
import business.domain.flight.AircraftOption;
import business.domain.flight.FlightEditData;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSummary;
import business.domain.flight.FlightUpdateCommand;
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
import java.util.function.Function;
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

/** Modal dialog for updating flight details or rescheduling an existing flight. */
public final class EditFlightDialog extends JDialog {
  private static final DateTimeFormatter LOCAL_DATE_TIME_FORMAT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
  private static final Color ERROR_COLOR = new Color(180, 35, 24);

  private final FlightEditData current;
  private final JComboBox<AircraftOption> aircraftBox;
  private final JComboBox<FlightScheduleStatus> statusBox =
      new JComboBox<>(FlightScheduleStatus.values());
  private final JTextField departureField =
      textField("edit-flight.departure", "YYYY-MM-DD HH:MM (e.g. 2026-12-20 09:00)");
  private final JTextField arrivalField =
      textField("edit-flight.arrival", "YYYY-MM-DD HH:MM (e.g. 2026-12-20 17:00)");
  private final JTextField seatCapacityField = textField("edit-flight.seat-capacity", "e.g. 180");
  private final JTextField fareField = textField("edit-flight.fare", "e.g. 498.00");
  private final JTextField currencyField = textField("edit-flight.currency", "e.g. CAD, USD");
  private final JLabel capacityHint = new JLabel(" ");
  private final JLabel errorLabel = new JLabel(" ");
  private FlightUpdateCommand result;

  private EditFlightDialog(Frame owner, FlightEditData current) {
    super(owner, "Edit / Reschedule Flight", true);
    this.current = Objects.requireNonNull(current, "current");
    FlightSummary summary = current.details().summary();

    aircraftBox = new JComboBox<>(current.availableAircraft().toArray(AircraftOption[]::new));
    aircraftBox.setName("edit-flight.aircraft");
    aircraftBox.setRenderer(new LiteralRenderer<>(EditFlightDialog::formatAircraft));
    selectCurrentAircraft();

    statusBox.setName("edit-flight.status");
    statusBox.setRenderer(new LiteralRenderer<>(FlightsPanel::formatStatus));
    statusBox.setSelectedItem(current.details().status());

    departureField.setText(formatLocalInput(summary.departureAtUtc(), summary.originTimeZone()));
    arrivalField.setText(formatLocalInput(summary.arrivalAtUtc(), summary.destinationTimeZone()));
    seatCapacityField.setText(Integer.toString(summary.seatCapacity()));
    fareField.setText(formatFareInput(summary.fareMinor(), summary.fareCurrency()));
    currencyField.setText(summary.fareCurrency());

    capacityHint.putClientProperty("html.disable", Boolean.TRUE);
    errorLabel.setName("edit-flight.error");
    errorLabel.setForeground(ERROR_COLOR);
    errorLabel.putClientProperty("html.disable", Boolean.TRUE);
    aircraftBox.addActionListener(event -> updateCapacityHint());
    updateCapacityHint();

    JLabel flightLabel =
        literalLabel(
            summary.flightNumber()
                + " - "
                + summary.airlineName()
                + " ("
                + summary.airlineCode()
                + ")");
    JLabel routeLabel = literalLabel(summary.originCode() + " -> " + summary.destinationCode());

    JPanel form = new JPanel(new GridBagLayout());
    form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
    addRow(form, 0, new JLabel("Flight"), flightLabel);
    addRow(form, 1, new JLabel("Route"), routeLabel);
    addRow(form, 2, new JLabel("Aircraft"), aircraftBox);
    addRow(form, 3, new JLabel("Status"), statusBox);
    addRow(
        form,
        4,
        new JLabel("Departure (" + summary.originCode() + " - " + summary.originTimeZone() + ")"),
        departureField);
    addRow(
        form,
        5,
        new JLabel(
            "Arrival (" + summary.destinationCode() + " - " + summary.destinationTimeZone() + ")"),
        arrivalField);
    addRow(form, 6, new JLabel("Seat capacity"), seatCapacityField);
    addRow(form, 7, new JLabel(" "), capacityHint);
    addRow(form, 8, new JLabel("Fare"), fareField);
    addRow(form, 9, new JLabel("Currency"), currencyField);
    if (current.bookedSeats() > 0) {
      JLabel note =
          literalLabel(
              "Rescheduling updates active reservations and appends a booking history snapshot.");
      addRow(form, 10, new JLabel(" "), note);
    }

    JButton submit = new JButton("Save changes");
    submit.setName("edit-flight.submit");
    submit.addActionListener(event -> onSubmit());

    JButton cancel = new JButton("Cancel");
    cancel.setName("edit-flight.cancel");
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

  public static Optional<FlightUpdateCommand> show(Frame owner, FlightEditData current) {
    EditFlightDialog dialog = new EditFlightDialog(owner, current);
    dialog.setVisible(true);
    return Optional.ofNullable(dialog.result);
  }

  static FlightUpdateCommand parseCommand(
      FlightEditData current,
      AircraftOption aircraft,
      FlightScheduleStatus status,
      String departureLocalText,
      String arrivalLocalText,
      String seatCapacityText,
      String fareText,
      String currencyText) {
    Objects.requireNonNull(current, "current");
    if (aircraft == null) {
      throw validation("aircraft", "Select an aircraft.");
    }
    if (status == null) {
      throw validation("status", "Select a flight status.");
    }
    FlightSummary summary = current.details().summary();
    Instant departureUtc =
        parseLocalDateTime(departureLocalText, summary.originTimeZone(), "departure", "Departure");
    Instant arrivalUtc =
        parseLocalDateTime(arrivalLocalText, summary.destinationTimeZone(), "arrival", "Arrival");
    int seatCapacity =
        parseSeatCapacity(seatCapacityText, current.bookedSeats(), aircraft.capacity());
    String currency = normalizeCurrency(currencyText);
    long fareMinor = AddFlightDialog.parseFareMinor(fareText, currency);

    return new FlightUpdateCommand(
        summary.flightId(),
        current.version(),
        aircraft.aircraftId(),
        seatCapacity,
        departureUtc,
        arrivalUtc,
        fareMinor,
        currency,
        status);
  }

  static String formatFareInput(long fareMinor, String currencyCode) {
    int fractionDigits;
    try {
      fractionDigits = Math.max(0, Currency.getInstance(currencyCode).getDefaultFractionDigits());
    } catch (IllegalArgumentException ignored) {
      fractionDigits = 2;
    }
    return BigDecimal.valueOf(fareMinor, fractionDigits).toPlainString();
  }

  private void onSubmit() {
    try {
      result =
          parseCommand(
              current,
              (AircraftOption) aircraftBox.getSelectedItem(),
              (FlightScheduleStatus) statusBox.getSelectedItem(),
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

  private void selectCurrentAircraft() {
    for (int index = 0; index < aircraftBox.getItemCount(); index++) {
      if (aircraftBox.getItemAt(index).aircraftId() == current.aircraftId()) {
        aircraftBox.setSelectedIndex(index);
        return;
      }
    }
  }

  private void updateCapacityHint() {
    AircraftOption aircraft = (AircraftOption) aircraftBox.getSelectedItem();
    if (aircraft == null) {
      capacityHint.setText(" ");
      return;
    }
    capacityHint.setText(
        "Currently booked: "
            + current.bookedSeats()
            + " · Maximum for selected aircraft: "
            + aircraft.capacity()
            + " seats");
  }

  private static String formatLocalInput(Instant utcInstant, ZoneId zoneId) {
    return LOCAL_DATE_TIME_FORMAT.format(utcInstant.atZone(zoneId));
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

  private static int parseSeatCapacity(String text, int bookedSeats, int maxCapacity) {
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
    if (parsed < bookedSeats) {
      throw validation(
          "seatCapacity",
          "Seat capacity cannot be less than currently booked seats (" + bookedSeats + ").");
    }
    if (parsed > maxCapacity) {
      throw validation(
          "seatCapacity",
          "Seat capacity cannot exceed the selected aircraft capacity (" + maxCapacity + ").");
    }
    return parsed;
  }

  private static String normalizeCurrency(String currencyText) {
    if (currencyText == null) {
      throw validation("fareCurrency", "Currency must be a 3-letter ISO code (for example, CAD).");
    }
    String normalized = currencyText.trim().toUpperCase(Locale.ROOT);
    if (normalized.length() != 3 || !normalized.chars().allMatch(c -> c >= 'A' && c <= 'Z')) {
      throw validation("fareCurrency", "Currency must be a 3-letter ISO code (for example, CAD).");
    }
    return normalized;
  }

  private static String formatAircraft(AircraftOption aircraft) {
    String base =
        FlightsPanel.formatAircraft(aircraft.model(), aircraft.registrationCode())
            + " - "
            + aircraft.capacity()
            + " seats";
    return aircraft.active() ? base : base + " (retired)";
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

  private static JLabel literalLabel(String text) {
    JLabel label = new JLabel(text);
    label.putClientProperty("html.disable", Boolean.TRUE);
    return label;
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
    private final Function<T, String> formatter;

    LiteralRenderer(Function<T, String> formatter) {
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
