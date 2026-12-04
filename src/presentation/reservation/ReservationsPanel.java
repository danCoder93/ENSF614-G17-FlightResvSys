package presentation.reservation;

import business.domain.account.UserRole;
import business.domain.payment.PaymentRecord;
import business.domain.reservation.Reservation;
import business.domain.reservation.ReservationRevision;
import java.awt.BorderLayout;
import java.awt.Component;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** A role-aware booking history table styled like the existing Flights panel. */
public final class ReservationsPanel extends JPanel {
  private final DefaultTableModel model =
      new DefaultTableModel(
          new String[] {
            "Reference",
            "Customer",
            "Flight",
            "Route",
            "Departure (Local)",
            "Passengers",
            "Total",
            "Status"
          },
          0) {
        @Override
        public boolean isCellEditable(int row, int column) {
          return false;
        }
      };
  private final JTable table = new JTable(model);
  private final JButton refresh = new JButton("Refresh bookings");
  private final JButton details = new JButton("View history");
  private final JButton pay = new JButton("Pay now");
  private final JButton cancel = new JButton("Cancel booking");
  private final JButton modify = new JButton("Modify booking");
  private final JLabel status = new JLabel(" ");
  private List<Reservation> rows = List.of();
  private boolean busy;

  public ReservationsPanel(
      UserRole role,
      Runnable reload,
      Consumer<Reservation> onDetails,
      Consumer<Reservation> onCancel,
      Consumer<Reservation> onModify) {
    this(role, reload, onDetails, onCancel, onModify, null);
  }

  /** {@code onPay} may be null, in which case no payment action is offered. */
  public ReservationsPanel(
      UserRole role,
      Runnable reload,
      Consumer<Reservation> onDetails,
      Consumer<Reservation> onCancel,
      Consumer<Reservation> onModify,
      Consumer<Reservation> onPay) {
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
    table.setName("reservations.table");
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setFillsViewportHeight(true);
    table.setAutoCreateRowSorter(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.setDefaultRenderer(Object.class, new LiteralCellRenderer());
    table.getColumnModel().getColumn(0).setPreferredWidth(120);
    table.getColumnModel().getColumn(4).setPreferredWidth(145);
    table.getColumnModel().getColumn(7).setPreferredWidth(110);
    add(new JScrollPane(table), BorderLayout.CENTER);
    JPanel actions = new JPanel();
    actions.add(refresh);
    actions.add(details);
    if (role == UserRole.CUSTOMER) {
      if (onPay != null) {
        actions.add(pay);
      }
      actions.add(cancel);
    }
    if (role == UserRole.FLIGHT_AGENT) {
      actions.add(modify);
    }
    JPanel footer = new JPanel(new BorderLayout(6, 6));
    footer.add(status, BorderLayout.CENTER);
    footer.add(actions, BorderLayout.EAST);
    add(footer, BorderLayout.SOUTH);
    refresh.setName("reservations.refresh");
    details.setName("reservations.history");
    pay.setName("reservations.pay");
    cancel.setName("reservations.cancel");
    modify.setName("reservations.modify");
    status.setName("reservations.status");
    refresh.addActionListener(event -> reload.run());
    details.addActionListener(
        event -> {
          if (selected() != null) onDetails.accept(selected());
        });
    cancel.addActionListener(
        event -> {
          var booking = selected();
          if (booking != null
              && JOptionPane.showConfirmDialog(
                      this,
                      "Cancel booking " + booking.confirmationCode() + "? Seats will be released.",
                      "Cancel booking",
                      JOptionPane.YES_NO_OPTION)
                  == JOptionPane.YES_OPTION) {
            onCancel.accept(booking);
          }
        });
    modify.addActionListener(
        event -> {
          if (selected() != null) onModify.accept(selected());
        });
    pay.addActionListener(
        event -> {
          if (selected() != null && onPay != null) onPay.accept(selected());
        });
    table.getSelectionModel().addListSelectionListener(event -> updateActions());
    updateActions();
  }

  public void showReservations(List<Reservation> bookings) {
    table.clearSelection();
    rows = List.copyOf(bookings);
    model.setRowCount(0);
    for (var booking : rows) {
      model.addRow(
          new Object[] {
            booking.confirmationCode(),
            booking.customerName(),
            booking.flightNumber(),
            booking.origin() + " -> " + booking.destination(),
            localTime(booking.departure(), booking.departureZone()),
            booking.passengers(),
            money(booking.totalMinor(), booking.currency()),
            label(booking.status())
          });
    }
    setStatus(rows.isEmpty() ? "No bookings found." : "Showing " + rows.size() + " bookings.");
    updateActions();
  }

  private Reservation selected() {
    int row = table.getSelectedRow();
    if (row < 0) return null;
    int index = table.convertRowIndexToModel(row);
    return index < rows.size() ? rows.get(index) : null;
  }

  public void setBusy(boolean busy) {
    this.busy = busy;
    table.setEnabled(!busy);
    updateActions();
  }

  private void updateActions() {
    var booking = selected();
    boolean editable =
        !busy && booking != null && booking.active() && booking.departure().isAfter(Instant.now());
    refresh.setEnabled(!busy);
    details.setEnabled(!busy && booking != null);
    cancel.setEnabled(editable);
    modify.setEnabled(editable);
    pay.setEnabled(editable && booking.status() == Reservation.Status.PENDING_PAYMENT);
  }

  public void setStatus(String message) {
    status.setText(message);
  }

  public void showHistory(Reservation booking, List<ReservationRevision> revisions) {
    showHistory(booking, revisions, List.of());
  }

  public void showHistory(
      Reservation booking, List<ReservationRevision> revisions, List<PaymentRecord> payments) {
    StringBuilder text = new StringBuilder(confirmation(booking));
    text.append("\n\nRevision history\n");
    for (var rev : revisions) {
      text.append("#")
          .append(rev.number())
          .append("  ")
          .append(rev.action())
          .append("  ")
          .append(label(rev.status()))
          .append("\n")
          .append(rev.flightNumber())
          .append("  ")
          .append(rev.origin())
          .append(" -> ")
          .append(rev.destination())
          .append("  ")
          .append(localTime(rev.departure(), rev.departureZone()))
          .append("\nPassengers: ")
          .append(rev.passengers())
          .append(" | ")
          .append(money(rev.totalMinor(), rev.currency()))
          .append("\nChanged: ")
          .append(rev.changedAt())
          .append("\n\n");
    }
    text.append("Payment attempts\n");
    if (payments.isEmpty()) {
      text.append("None recorded.\n");
    }
    for (var payment : payments) {
      text.append(payment.status())
          .append("  ")
          .append(money(payment.amountMinor(), payment.currency()))
          .append("  for revision #")
          .append(payment.pricedRevision())
          .append("\nAttempted: ")
          .append(payment.attemptedAt())
          .append(payment.completedAt() == null ? "" : "  Completed: " + payment.completedAt())
          .append("\n\n");
    }
    JTextArea area = new JTextArea(text.toString(), 18, 57);
    area.setEditable(false);
    area.setCaretPosition(0);
    JOptionPane.showMessageDialog(
        this, new JScrollPane(area), "Booking history", JOptionPane.INFORMATION_MESSAGE);
  }

  public static String confirmation(Reservation booking) {
    return "Booking reference: "
        + booking.confirmationCode()
        + "\nCustomer: "
        + booking.customerName()
        + "\nFlight: "
        + booking.flightNumber()
        + " ("
        + booking.origin()
        + " -> "
        + booking.destination()
        + ")"
        + "\nDeparture: "
        + localTime(booking.departure(), booking.departureZone())
        + "\nPassengers: "
        + booking.passengers()
        + "\nTotal: "
        + money(booking.totalMinor(), booking.currency())
        + "\nBooked (UTC): "
        + booking.bookedAt()
        + "\nStatus: "
        + label(booking.status());
  }

  public static String money(long minor, String currency) {
    int digits;
    try {
      digits = Math.max(0, Currency.getInstance(currency).getDefaultFractionDigits());
    } catch (IllegalArgumentException exception) {
      digits = 2;
    }
    return currency + " " + BigDecimal.valueOf(minor, digits).toPlainString();
  }

  public static String localTime(Instant instant, ZoneId zone) {
    return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.ROOT)
        .format(instant.atZone(zone));
  }

  private static String label(Reservation.Status status) {
    return switch (status) {
      case PENDING_PAYMENT -> "Pending payment";
      case CONFIRMED -> "Confirmed";
      case CANCELLED -> "Cancelled";
    };
  }

  private static final class LiteralCellRenderer extends DefaultTableCellRenderer {
    @Override
    public Component getTableCellRendererComponent(
        JTable table, Object value, boolean selected, boolean focus, int row, int column) {
      Component component =
          super.getTableCellRendererComponent(table, value, selected, focus, row, column);
      if (component instanceof JComponent jc) jc.putClientProperty("html.disable", Boolean.TRUE);
      return component;
    }
  }
}
