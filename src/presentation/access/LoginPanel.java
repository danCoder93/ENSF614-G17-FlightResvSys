package presentation.access;

import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.BiConsumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

/** Login form that snapshots the password before clearing the Swing field. */
public final class LoginPanel extends JPanel {
  private final JTextField email = new JTextField(28);
  private final JPasswordField password = new JPasswordField(28);
  private final JButton submit = new JButton("Sign in");
  private final JButton register = new JButton("Create customer account");
  private final JLabel status = new JLabel(" ");

  public LoginPanel(BiConsumer<String, char[]> onLogin, Runnable onRegister) {
    Objects.requireNonNull(onLogin, "onLogin");
    Objects.requireNonNull(onRegister, "onRegister");
    setLayout(new BorderLayout());
    setBorder(BorderFactory.createEmptyBorder(30, 40, 30, 40));

    JPanel form = new JPanel(new GridBagLayout());
    GridBagConstraints constraints = new GridBagConstraints();
    constraints.insets = new Insets(6, 6, 6, 6);
    constraints.anchor = GridBagConstraints.LINE_END;
    addRow(form, constraints, 0, "Email", email);
    addRow(form, constraints, 1, "Password", password);
    email.setName("login.email");
    password.setName("login.password");
    submit.setName("login.submit");
    register.setName("login.register");
    status.setName("login.status");

    constraints.gridx = 1;
    constraints.gridy = 2;
    constraints.anchor = GridBagConstraints.LINE_START;
    JPanel actions = new JPanel();
    actions.add(submit);
    actions.add(register);
    form.add(actions, constraints);
    constraints.gridy = 3;
    form.add(status, constraints);
    add(form, BorderLayout.CENTER);

    submit.addActionListener(
        event -> {
          char[] secret = password.getPassword();
          password.setText("");
          status.setText(" ");
          try {
            onLogin.accept(email.getText(), secret);
          } catch (RuntimeException exception) {
            Arrays.fill(secret, '\0');
            status.setText(AccessErrorMessages.forFailure(exception));
          }
        });
    register.addActionListener(event -> onRegister.run());
  }

  public void setEmail(String value) {
    email.setText(value == null ? "" : value);
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  public void setBusy(boolean busy) {
    submit.setEnabled(!busy);
    register.setEnabled(!busy);
  }

  public void clearProtectedState() {
    password.setText("");
    setStatus(" ");
  }

  private static void addRow(
      JPanel form,
      GridBagConstraints constraints,
      int row,
      String label,
      java.awt.Component field) {
    constraints.gridy = row;
    constraints.gridx = 0;
    constraints.anchor = GridBagConstraints.LINE_END;
    form.add(new JLabel(label + ":"), constraints);
    constraints.gridx = 1;
    constraints.anchor = GridBagConstraints.LINE_START;
    form.add(field, constraints);
  }
}
