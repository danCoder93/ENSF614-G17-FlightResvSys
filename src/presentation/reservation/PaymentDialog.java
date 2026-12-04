package presentation.reservation;

import business.domain.access.AccessFailure;
import business.domain.payment.CardDetails;
import business.domain.reservation.Reservation;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;

/** Collects simulated card details for one booking; nothing typed here is stored or logged. */
public final class PaymentDialog {
  private static final DateTimeFormatter EXPIRY = DateTimeFormatter.ofPattern("MM/uu", Locale.ROOT);

  private PaymentDialog() {}

  public static Optional<CardDetails> show(Component parent, Reservation booking) {
    return new Form(parent, booking).show();
  }

  /** Parses MM/YY; returns empty when the text is not a month and two-digit year. */
  static Optional<YearMonth> parseExpiry(String text) {
    try {
      return Optional.of(YearMonth.parse(text == null ? "" : text.strip(), EXPIRY));
    } catch (DateTimeParseException exception) {
      return Optional.empty();
    }
  }

  private static final class Form {
    private final JDialog dialog;
    private final JTextField holder = new JTextField(24);
    private final JTextField number = new JTextField(24);
    private final JTextField expiry = new JTextField(6);
    private final JPasswordField code = new JPasswordField(5);
    private final JLabel error = new JLabel(" ");
    private CardDetails result;

    Form(Component parent, Reservation booking) {
      dialog =
          new JDialog(
              SwingUtilities.getWindowAncestor(parent),
              "Pay for " + booking.confirmationCode(),
              JDialog.DEFAULT_MODALITY_TYPE);
      holder.setName("payment.holder");
      number.setName("payment.number");
      expiry.setName("payment.expiry");
      code.setName("payment.code");
      error.setName("payment.error");
      JPanel fields = new JPanel(new GridBagLayout());
      fields.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
      JLabel amount =
          new JLabel(
              "Amount due: " + ReservationsPanel.money(booking.totalMinor(), booking.currency()));
      row(fields, 0, null, amount);
      row(fields, 1, "Cardholder name", holder);
      row(fields, 2, "Card number", number);
      row(fields, 3, "Expiry (MM/YY)", expiry);
      row(fields, 4, "Security code", code);
      row(
          fields,
          5,
          null,
          new JLabel("Simulation only: use 4242 4242 4242 4242. No payment is processed."));
      row(fields, 6, null, error);
      JButton pay =
          new JButton("Pay " + ReservationsPanel.money(booking.totalMinor(), booking.currency()));
      JButton cancel = new JButton("Cancel");
      pay.setName("payment.submit");
      cancel.setName("payment.cancel");
      pay.addActionListener(event -> submit());
      cancel.addActionListener(event -> dialog.dispose());
      JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
      buttons.add(cancel);
      buttons.add(pay);
      dialog.setLayout(new BorderLayout());
      dialog.add(fields, BorderLayout.CENTER);
      dialog.add(buttons, BorderLayout.SOUTH);
      dialog.getRootPane().setDefaultButton(pay);
      dialog.pack();
      dialog.setLocationRelativeTo(parent);
    }

    Optional<CardDetails> show() {
      dialog.setVisible(true); // Modal: returns after the dialog is disposed.
      return Optional.ofNullable(result);
    }

    private void submit() {
      char[] secret = code.getPassword();
      try {
        var month =
            parseExpiry(expiry.getText())
                .orElseThrow(
                    () ->
                        new AccessFailure(
                            AccessFailure.Code.VALIDATION, "expiry", "Enter the expiry as MM/YY."));
        result = new CardDetails(holder.getText(), number.getText(), month, new String(secret));
        dialog.dispose();
      } catch (AccessFailure failure) {
        error.setText(failure.getMessage());
      } finally {
        Arrays.fill(secret, '\0');
      }
    }

    private static void row(JPanel panel, int y, String label, Component field) {
      GridBagConstraints c = new GridBagConstraints();
      c.gridy = y;
      c.insets = new Insets(3, 3, 3, 3);
      c.anchor = GridBagConstraints.WEST;
      if (label == null) {
        c.gridx = 0;
        c.gridwidth = 2;
        panel.add(field, c);
        return;
      }
      c.gridx = 0;
      panel.add(new JLabel(label), c);
      c.gridx = 1;
      panel.add(field, c);
    }
  }
}
