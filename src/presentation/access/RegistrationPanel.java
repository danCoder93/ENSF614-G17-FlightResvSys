package presentation.access;

import business.application.access.RegistrationService;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

/** Registration fields shared by self-service and staff-assisted creation. */
public final class RegistrationPanel extends JPanel {
  private final JTextField firstName = new JTextField(26);
  private final JTextField lastName = new JTextField(26);
  private final JTextField email = new JTextField(26);
  private final JTextField phone = new JTextField(26);
  private final JPasswordField password = new JPasswordField(26);
  private final JPasswordField confirmation = new JPasswordField(26);
  private final JButton submit = new JButton("Create customer account");
  private final JButton back = new JButton("Back");
  private final JLabel status = new JLabel(" ");

  public RegistrationPanel(Consumer<RegistrationService.Command> onRegister, Runnable onBack) {
    Objects.requireNonNull(onRegister, "onRegister");
    Objects.requireNonNull(onBack, "onBack");
    setLayout(new GridBagLayout());
    setBorder(BorderFactory.createEmptyBorder(20, 30, 20, 30));
    GridBagConstraints constraints = new GridBagConstraints();
    constraints.insets = new Insets(4, 6, 4, 6);
    addRow(constraints, 0, "First name", firstName, "registration.first-name");
    addRow(constraints, 1, "Last name", lastName, "registration.last-name");
    addRow(constraints, 2, "Email", email, "registration.email");
    addRow(constraints, 3, "Phone (optional)", phone, "registration.phone");
    addRow(constraints, 4, "Password", password, "registration.password");
    addRow(constraints, 5, "Confirm password", confirmation, "registration.confirmation");
    submit.setName("registration.submit");
    back.setName("registration.back");
    status.setName("registration.status");
    constraints.gridx = 1;
    constraints.gridy = 6;
    constraints.anchor = GridBagConstraints.LINE_START;
    JPanel actions = new JPanel();
    actions.add(submit);
    actions.add(back);
    add(actions, constraints);
    constraints.gridy = 7;
    add(status, constraints);

    submit.addActionListener(
        event -> {
          char[] suppliedPassword = password.getPassword();
          char[] suppliedConfirmation = confirmation.getPassword();
          RegistrationService.Command command =
              new RegistrationService.Command(
                  firstName.getText(),
                  lastName.getText(),
                  email.getText(),
                  suppliedPassword,
                  suppliedConfirmation,
                  phone.getText());
          Arrays.fill(suppliedPassword, '\0');
          Arrays.fill(suppliedConfirmation, '\0');
          password.setText("");
          confirmation.setText("");
          status.setText(" ");
          try {
            onRegister.accept(command);
          } catch (RuntimeException exception) {
            command.close();
            status.setText(AccessErrorMessages.forFailure(exception));
          }
        });
    back.addActionListener(event -> onBack.run());
  }

  public void setBusy(boolean busy) {
    submit.setEnabled(!busy);
    back.setEnabled(!busy);
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  public void clearSecrets() {
    password.setText("");
    confirmation.setText("");
  }

  public void clearForm() {
    firstName.setText("");
    lastName.setText("");
    email.setText("");
    phone.setText("");
    clearSecrets();
    setStatus(" ");
  }

  private void addRow(
      GridBagConstraints constraints, int row, String label, JTextField field, String name) {
    field.setName(name);
    constraints.gridy = row;
    constraints.gridx = 0;
    constraints.anchor = GridBagConstraints.LINE_END;
    add(new JLabel(label + ":"), constraints);
    constraints.gridx = 1;
    constraints.anchor = GridBagConstraints.LINE_START;
    add(field, constraints);
  }
}
