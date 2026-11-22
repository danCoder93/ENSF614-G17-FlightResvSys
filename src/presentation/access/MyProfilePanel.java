package presentation.access;

import business.application.access.CustomerService;
import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** Customer's editable personal profile with authentication and staff identity read-only. */
public final class MyProfilePanel extends JPanel {
  private final JTextField loginEmail = new JTextField(28);
  private final JTextField employeeNumber = new JTextField(28);
  private final PersonalDetailsForm personalDetails = new PersonalDetailsForm("my-profile", 28);
  private final JButton refresh = new JButton("Reload profile");
  private final JButton save = new JButton("Save profile");
  private final JLabel status = new JLabel(" ");
  private final Consumer<CustomerProfileEdit> onSave;
  private final Consumer<Throwable> onInvalid;
  private final Runnable onRefresh;
  private CustomerProfile profile;
  private boolean busy;

  public MyProfilePanel(
      Consumer<CustomerProfileEdit> onSave, Consumer<Throwable> onInvalid, Runnable onRefresh) {
    this.onSave = Objects.requireNonNull(onSave, "onSave");
    this.onInvalid = Objects.requireNonNull(onInvalid, "onInvalid");
    this.onRefresh = Objects.requireNonNull(onRefresh, "onRefresh");
    setLayout(new BorderLayout(8, 8));
    setBorder(BorderFactory.createEmptyBorder(18, 24, 18, 24));

    loginEmail.setName("my-profile.login-email");
    loginEmail.setEditable(false);
    employeeNumber.setName("my-profile.employee-number");
    employeeNumber.setEditable(false);
    JPanel identity = new JPanel(new GridLayout(2, 2, 6, 6));
    identity.add(new JLabel("Login email:"));
    identity.add(loginEmail);
    identity.add(new JLabel("Employee number:"));
    identity.add(employeeNumber);
    add(identity, BorderLayout.NORTH);
    add(personalDetails, BorderLayout.CENTER);

    refresh.setName("my-profile.refresh");
    save.setName("my-profile.save");
    status.setName("my-profile.status");
    JPanel footer = new JPanel(new BorderLayout(6, 6));
    JPanel actions = new JPanel();
    actions.add(refresh);
    actions.add(save);
    footer.add(actions, BorderLayout.NORTH);
    footer.add(status, BorderLayout.SOUTH);
    add(footer, BorderLayout.SOUTH);

    refresh.addActionListener(
        event -> {
          setStatus("Reloading will replace any unsaved profile edits.");
          onRefresh.run();
        });
    save.addActionListener(event -> saveProfile());
    updateEditorState();
  }

  public void display(CustomerService.MyProfileView view) {
    Objects.requireNonNull(view, "view");
    loginEmail.setText(view.loginEmail());
    employeeNumber.setText(view.employeeNumber() == null ? "" : view.employeeNumber());
    display(view.customerProfile());
  }

  public void display(CustomerProfile customerProfile) {
    profile = Objects.requireNonNull(customerProfile, "customerProfile");
    personalDetails.display(profile.details());
    status.setText(" ");
    updateEditorState();
  }

  public void setBusy(boolean busy) {
    this.busy = busy;
    updateEditorState();
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  private void saveProfile() {
    if (profile == null || busy) {
      return;
    }
    final PersonalDetails details;
    try {
      details = personalDetails.readDetails();
    } catch (RuntimeException exception) {
      onInvalid.accept(exception);
      return;
    }
    onSave.accept(new CustomerProfileEdit(profile.customerId(), profile.version(), details));
  }

  private void updateEditorState() {
    boolean editable = profile != null && !busy;
    personalDetails.setEditable(editable);
    save.setEnabled(editable);
    refresh.setEnabled(!busy);
  }
}
