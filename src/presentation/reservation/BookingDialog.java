package presentation.reservation;

import business.domain.flight.FlightSummary;
import business.domain.reservation.Reservation;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.text.ParseException;
import java.util.List;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFormattedTextField;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import javax.swing.JSpinner;
import javax.swing.KeyStroke;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Shared form for a new booking or a flight agent's change to an existing booking. */
public final class BookingDialog {
  private static final int CONTENT_WIDTH = 600;
  private static final int SECTION_GAP = 12;

  private BookingDialog() {}

  public record Selection(FlightSummary flight, int passengers) {}

  public static Optional<Selection> show(
      Component parent, List<FlightSummary> flights, Reservation booking) {
    if (flights.isEmpty()) {
      JOptionPane.showMessageDialog(parent, "No upcoming flights are available.");
      return Optional.empty();
    }
    return new BookingForm(parent, flights, booking).show();
  }

  /** Owns only the form state; ReservationService still validates and persists the booking. */
  private static final class BookingForm {
    private final Reservation booking;
    private final JDialog dialog;
    private final JComboBox<FlightSummary> choices;
    private final JSpinner count;
    private final JFormattedTextField countField;
    private final JLabel route = valueLabel("booking.route", 22, true);
    private final JLabel flightName = valueLabel("booking.flight", 14, false);
    private final JLabel departure = valueLabel("booking.departure", 13, true);
    private final JLabel arrival = valueLabel("booking.arrival", 13, true);
    private final JLabel seats = valueLabel("booking.seats", 14, true);
    private final JLabel fare = valueLabel("booking.fare", 14, true);
    private final JLabel total = valueLabel("booking.total", 24, true);
    private final JLabel feedback = new JLabel(" ");
    private Selection selection;

    BookingForm(Component parent, List<FlightSummary> flights, Reservation booking) {
      this.booking = booking;
      boolean modifying = booking != null;
      dialog =
          new JDialog(
              parent instanceof Window window
                  ? window
                  : parent == null ? null : SwingUtilities.getWindowAncestor(parent),
              modifying ? "Modify booking" : "Create booking",
              Dialog.ModalityType.APPLICATION_MODAL);
      dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
      dialog.setName("booking.dialog");

      choices = new JComboBox<>(flights.toArray(FlightSummary[]::new));
      choices.setName("booking.flightChoice");
      choices.setRenderer(new FlightRenderer());
      // Keep long flight lists from making the dialog excessively wide.
      choices.setPreferredSize(new Dimension(520, choices.getPreferredSize().height + 6));
      if (modifying) {
        flights.stream()
            .filter(f -> f.flightId() == booking.flightId())
            .findFirst()
            .ifPresent(choices::setSelectedItem);
      }
      count =
          new JSpinner(
              new SpinnerNumberModel(
                  modifying ? booking.passengers() : 1, 1, Integer.MAX_VALUE, 1));
      count.setName("booking.passengers");
      count.setPreferredSize(new Dimension(112, count.getPreferredSize().height + 6));
      countField = ((JSpinner.DefaultEditor) count.getEditor()).getTextField();
      countField.setHorizontalAlignment(SwingConstants.LEFT);
      // Preserve invalid typed input until confirmation, so it is not silently reverted.
      countField.setFocusLostBehavior(JFormattedTextField.PERSIST);
      feedback.setName("booking.feedback");
      feedback.putClientProperty("html.disable", Boolean.TRUE);
      if (UIManager.getColor("Component.error.focusedBorderColor") != null) {
        feedback.setForeground(UIManager.getColor("Component.error.focusedBorderColor"));
      }

      JPanel content = new JPanel(new BorderLayout(0, SECTION_GAP));
      content.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
      content.add(buildHeader(modifying), BorderLayout.NORTH);
      JPanel sections = verticalPanel();
      // Customers already selected a flight in FlightsPanel; agents can choose a replacement.
      if (modifying || flights.size() > 1) {
        sections.add(labeled("Select flight", choices));
        sections.add(Box.createVerticalStrut(SECTION_GAP));
      }
      sections.add(buildFlightSection());
      sections.add(Box.createVerticalStrut(SECTION_GAP));
      sections.add(buildPassengerSection());
      sections.add(Box.createVerticalStrut(SECTION_GAP));
      sections.add(buildSummarySection(modifying));
      content.add(sections, BorderLayout.CENTER);
      content.add(buildFooter(modifying), BorderLayout.SOUTH);
      dialog.setContentPane(content);

      // The same quote is refreshed whenever the selected flight or passenger count changes.
      choices.addActionListener(event -> refreshQuote());
      count.addChangeListener(event -> refreshQuote());
      // Update the displayed quote while the customer types, not just on spinner clicks.
      countField
          .getDocument()
          .addDocumentListener(
              new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent event) {
                  refreshQuote();
                }

                @Override
                public void removeUpdate(DocumentEvent event) {
                  refreshQuote();
                }

                @Override
                public void changedUpdate(DocumentEvent event) {
                  refreshQuote();
                }
              });
      refreshQuote();
      dialog.pack();
      dialog.setSize(Math.max(dialog.getWidth(), CONTENT_WIDTH), dialog.getHeight());
      dialog.setMinimumSize(dialog.getSize());
      dialog.setLocationRelativeTo(parent);
    }

    Optional<Selection> show() {
      dialog.setVisible(true);
      return Optional.ofNullable(selection);
    }

    private JPanel buildHeader(boolean modifying) {
      JPanel header = verticalPanel();
      header.add(heading(modifying ? "Modify reservation" : "Book your flight", 24));
      header.add(Box.createVerticalStrut(5));
      header.add(
          plainLabel(
              modifying
                  ? "Booking reference: " + booking.confirmationCode()
                  : "Review your flight and choose the number of passengers."));
      return header;
    }

    private JPanel buildFlightSection() {
      JPanel panel = section("Flight details");
      panel.add(route);
      panel.add(Box.createVerticalStrut(3));
      panel.add(flightName);
      panel.add(Box.createVerticalStrut(12));
      JPanel times = new JPanel(new GridLayout(1, 2, 18, 0));
      times.setAlignmentX(Component.LEFT_ALIGNMENT);
      times.add(labeled("Departure (local time)", departure));
      times.add(labeled("Arrival (local time)", arrival));
      panel.add(times);
      return panel;
    }

    private JPanel buildPassengerSection() {
      JPanel panel = section("Passengers");
      JPanel fields = new JPanel(new GridBagLayout());
      fields.setAlignmentX(Component.LEFT_ALIGNMENT);
      GridBagConstraints c = new GridBagConstraints();
      c.gridy = 0;
      c.anchor = GridBagConstraints.NORTHWEST;
      c.insets = new Insets(0, 0, 0, 24);
      fields.add(labeled("Number of passengers", count), c);
      c.gridx = 1;
      c.weightx = 1;
      c.fill = GridBagConstraints.HORIZONTAL;
      c.insets = new Insets(0, 0, 0, 0);
      fields.add(labeled("Seats available for this booking", seats), c);
      panel.add(fields);
      return panel;
    }

    private JPanel buildSummarySection(boolean modifying) {
      JPanel panel = section("Fare summary");
      JPanel fareRow = new JPanel(new BorderLayout(12, 0));
      fareRow.setAlignmentX(Component.LEFT_ALIGNMENT);
      fareRow.add(new JLabel("Fare per passenger"), BorderLayout.WEST);
      fareRow.add(fare, BorderLayout.EAST);
      panel.add(fareRow);
      panel.add(Box.createVerticalStrut(10));
      JSeparator separator = new JSeparator();
      separator.setAlignmentX(Component.LEFT_ALIGNMENT);
      panel.add(separator);
      panel.add(Box.createVerticalStrut(10));
      JPanel totalRow = new JPanel(new BorderLayout(12, 0));
      totalRow.setAlignmentX(Component.LEFT_ALIGNMENT);
      totalRow.add(heading("Booking total", 16), BorderLayout.WEST);
      totalRow.add(total, BorderLayout.EAST);
      panel.add(totalRow);
      if (!modifying) {
        panel.add(Box.createVerticalStrut(8));
        panel.add(plainLabel("Payment is separate. Your reservation will be pending payment."));
      }
      return panel;
    }

    private JPanel buildFooter(boolean modifying) {
      JButton cancel = new JButton("Cancel");
      JButton confirm = new JButton(modifying ? "Save changes" : "Create booking");
      cancel.setName("booking.cancel");
      confirm.setName("booking.confirm");
      cancel.addActionListener(event -> dialog.dispose());
      confirm.addActionListener(event -> confirmSelection());
      JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
      actions.add(cancel);
      actions.add(confirm);
      JPanel footer = new JPanel(new BorderLayout(0, 8));
      footer.add(feedback, BorderLayout.NORTH);
      footer.add(actions, BorderLayout.EAST);
      dialog.getRootPane().setDefaultButton(confirm);
      dialog
          .getRootPane()
          .registerKeyboardAction(
              event -> dialog.dispose(),
              KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
              JComponent.WHEN_IN_FOCUSED_WINDOW);
      return footer;
    }

    private FlightSummary selectedFlight() {
      return (FlightSummary) choices.getSelectedItem();
    }

    private long availableSeats(FlightSummary flight) {
      // When changing the same flight, the reservation already holds its original seats.
      return flight.availableSeats()
          + (booking != null && booking.flightId() == flight.flightId()
              ? (long) booking.passengers()
              : 0L);
    }

    private void refreshQuote() {
      FlightSummary flight = selectedFlight();
      route.setText(flight.originCode() + "  \u2192  " + flight.destinationCode());
      flightName.setText(flight.flightNumber() + "  |  " + flight.airlineName());
      departure.setText(
          ReservationsPanel.localTime(flight.departureAtUtc(), flight.originTimeZone()));
      arrival.setText(
          ReservationsPanel.localTime(flight.arrivalAtUtc(), flight.destinationTimeZone()));
      seats.setText(Long.toString(availableSeats(flight)));
      fare.setText(ReservationsPanel.money(flight.fareMinor(), flight.fareCurrency()));
      int passengers;
      try {
        passengers =
            ((Number) countField.getFormatter().stringToValue(countField.getText())).intValue();
        if (passengers <= 0) {
          throw new ParseException("Passenger count must be positive", 0);
        }
      } catch (ParseException exception) {
        total.setText("—");
        feedback.setText("Enter a valid passenger count.");
        return;
      }
      feedback.setText(passengers > availableSeats(flight) ? "Not enough available seats." : " ");
      try {
        total.setText(
            ReservationsPanel.money(
                Math.multiplyExact(flight.fareMinor(), passengers), flight.fareCurrency()));
      } catch (ArithmeticException exception) {
        total.setText("Total too large");
        feedback.setText("Reduce the passenger count to calculate the total.");
      }
    }

    private void confirmSelection() {
      // Commit typed values as well as spinner-arrow changes before accepting the form.
      try {
        count.commitEdit();
      } catch (ParseException exception) {
        feedback.setText("Enter a valid passenger count.");
        return;
      }
      FlightSummary flight = selectedFlight();
      int passengers = ((Number) count.getValue()).intValue();
      if (passengers <= 0 || passengers > availableSeats(flight)) {
        feedback.setText("Not enough available seats.");
        return;
      }
      try {
        Math.multiplyExact(flight.fareMinor(), passengers);
      } catch (ArithmeticException exception) {
        feedback.setText("Reduce the passenger count to calculate the total.");
        return;
      }
      selection = new Selection(flight, passengers);
      dialog.dispose();
    }
  }

  private static JPanel verticalPanel() {
    JPanel panel = new JPanel();
    panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
    panel.setAlignmentX(Component.LEFT_ALIGNMENT);
    return panel;
  }

  private static JPanel section(String title) {
    JPanel panel = verticalPanel();
    // Use the installed look-and-feel's border and font, rather than a separate color scheme.
    panel.setBorder(
        BorderFactory.createCompoundBorder(
            BorderFactory.createTitledBorder(title),
            BorderFactory.createEmptyBorder(6, 12, 10, 12)));
    return panel;
  }

  private static JPanel labeled(String text, JComponent component) {
    JPanel panel = verticalPanel();
    JLabel label = plainLabel(text);
    label.setLabelFor(component);
    panel.add(label);
    panel.add(Box.createVerticalStrut(5));
    component.setAlignmentX(Component.LEFT_ALIGNMENT);
    panel.add(component);
    return panel;
  }

  private static JLabel plainLabel(String text) {
    JLabel label = new JLabel(text);
    label.setAlignmentX(Component.LEFT_ALIGNMENT);
    label.putClientProperty("html.disable", Boolean.TRUE);
    return label;
  }

  private static JLabel heading(String text, int size) {
    JLabel label = valueLabel(null, size, true);
    label.setText(text);
    return label;
  }

  private static JLabel valueLabel(String name, int size, boolean bold) {
    JLabel label = new JLabel();
    label.setName(name);
    label.setAlignmentX(Component.LEFT_ALIGNMENT);
    label.putClientProperty("html.disable", Boolean.TRUE);
    label.setFont(label.getFont().deriveFont(bold ? Font.BOLD : Font.PLAIN, (float) size));
    return label;
  }

  private static final class FlightRenderer extends DefaultListCellRenderer {
    @Override
    public Component getListCellRendererComponent(
        JList<?> list, Object value, int index, boolean selected, boolean focus) {
      super.getListCellRendererComponent(list, value, index, selected, focus);
      putClientProperty("html.disable", Boolean.TRUE);
      if (value instanceof FlightSummary flight) {
        setText(
            flight.flightNumber()
                + " | "
                + flight.originCode()
                + " \u2192 "
                + flight.destinationCode()
                + " | "
                + ReservationsPanel.localTime(flight.departureAtUtc(), flight.originTimeZone()));
      }
      return this;
    }
  }
}
