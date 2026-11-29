package presentation.access;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.CustomerService;
import business.domain.account.AccountStatus;
import business.domain.account.UserAccount;
import business.domain.account.UserRole;
import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import business.domain.customer.ProfileStatus;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicHTML;
import org.junit.jupiter.api.Test;

class AccessPanelTest {
  @Test
  void loginPanelCopiesFieldsAndSubmitsOnEdtThenClearsPasswordField() throws Exception {
    var submittedEmail = new AtomicReference<String>();
    var submittedPassword = new AtomicReference<char[]>();
    var callbackOnEdt = new AtomicBoolean();
    var panel = new AtomicReference<LoginPanel>();
    SwingUtilities.invokeAndWait(
        () -> {
          panel.set(
              new LoginPanel(
                  (email, password) -> {
                    submittedEmail.set(email);
                    submittedPassword.set(password);
                    callbackOnEdt.set(SwingUtilities.isEventDispatchThread());
                  },
                  () -> {}));
          find(panel.get(), "login.email", JTextField.class).setText("person@example.test");
          find(panel.get(), "login.password", javax.swing.JPasswordField.class)
              .setText("a login password");
          find(panel.get(), "login.submit", AbstractButton.class).doClick();
          assertEquals(
              0,
              find(panel.get(), "login.password", javax.swing.JPasswordField.class)
                  .getPassword()
                  .length);
        });

    assertEquals("person@example.test", submittedEmail.get());
    assertArrayEquals("a login password".toCharArray(), submittedPassword.get());
    assertTrue(callbackOnEdt.get());
    java.util.Arrays.fill(submittedPassword.get(), '\0');
  }

  @Test
  void registrationPanelCreatesDefensiveCommandAndClearsSecretWidgets() throws Exception {
    var submitted = new AtomicReference<business.application.access.RegistrationService.Command>();
    var panel = new AtomicReference<RegistrationPanel>();
    SwingUtilities.invokeAndWait(
        () -> {
          panel.set(new RegistrationPanel(submitted::set, () -> {}));
          find(panel.get(), "registration.first-name", JTextField.class).setText("Casey");
          find(panel.get(), "registration.last-name", JTextField.class).setText("Customer");
          find(panel.get(), "registration.email", JTextField.class).setText("casey@example.test");
          find(panel.get(), "registration.password", javax.swing.JPasswordField.class)
              .setText("correct horse battery staple");
          find(panel.get(), "registration.confirmation", javax.swing.JPasswordField.class)
              .setText("correct horse battery staple");
          find(panel.get(), "registration.phone", JTextField.class).setText(" ");
          find(panel.get(), "registration.submit", AbstractButton.class).doClick();
          assertEquals(
              0,
              find(panel.get(), "registration.password", javax.swing.JPasswordField.class)
                  .getPassword()
                  .length);
        });

    assertEquals("Casey", submitted.get().firstName());
    assertEquals("correct horse battery staple", new String(submitted.get().passwordCopy()));
    submitted.get().close();
  }

  @Test
  void authenticatedPanelsConstructOnEdtAndKeepLoginIdentityReadOnly() throws Exception {
    var constructedOnEdt = new AtomicBoolean();
    SwingUtilities.invokeAndWait(
        () -> {
          constructedOnEdt.set(SwingUtilities.isEventDispatchThread());
          var profile =
              new CustomerProfile(
                  1,
                  1,
                  new PersonalDetails("Casey", "Customer", "contact@example.test", null),
                  ProfileStatus.ACTIVE,
                  Instant.parse("2026-11-21T10:00:00Z"),
                  0);
          var myProfile = new MyProfilePanel(ignored -> {}, ignored -> {}, () -> {});
          myProfile.display(
              new CustomerService.MyProfileView(profile, "login@example.test", "EMP-000001"));
          assertFalse(find(myProfile, "my-profile.login-email", JTextField.class).isEditable());
          assertFalse(find(myProfile, "my-profile.employee-number", JTextField.class).isEditable());

          var customers =
              new CustomersPanel(() -> {}, ignored -> {}, ignored -> {}, () -> {}, ignored -> {});
          customers.showCustomers(List.of(profile));
          var users = new ManageUsersPanel(() -> {}, ignored -> {}, ignored -> {});
          users.showAccounts(
              List.of(
                  new UserAccount(
                      1,
                      "login@example.test",
                      UserRole.CUSTOMER,
                      AccountStatus.ACTIVE,
                      Instant.parse("2026-11-21T10:00:00Z"),
                      0)));
        });
    assertTrue(constructedOnEdt.get());
  }

  @Test
  @SuppressWarnings("unchecked")
  void customerControlledNamesAndEmailsRenderAsLiteralText() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          String hostileMarkup = "<html><img src='http://127.0.0.1/image'>";
          var customer =
              new CustomerProfile(
                  1,
                  1,
                  new PersonalDetails(hostileMarkup, "Customer", "contact@example.test", null),
                  ProfileStatus.ACTIVE,
                  Instant.parse("2026-11-21T10:00:00Z"),
                  0);
          var customers =
              new CustomersPanel(() -> {}, ignored -> {}, ignored -> {}, () -> {}, ignored -> {});
          customers.showCustomers(List.of(customer));
          JList<CustomerProfile> customerList = find(customers, "customers.list", JList.class);
          JLabel customerLabel =
              (JLabel)
                  customerList
                      .getCellRenderer()
                      .getListCellRendererComponent(customerList, customer, 0, false, false);
          assertEquals(null, customerLabel.getClientProperty(BasicHTML.propertyKey));
          assertTrue(customerLabel.getText().startsWith("&lt;html&gt;"));

          var users = new ManageUsersPanel(() -> {}, ignored -> {}, ignored -> {});
          String hostileEmail = "<html><img>@example.test";
          UserAccount account =
              new UserAccount(
                  1,
                  hostileEmail,
                  UserRole.CUSTOMER,
                  AccountStatus.ACTIVE,
                  Instant.parse("2026-11-21T10:00:00Z"),
                  0);
          users.showAccounts(List.of(account));
          JList<UserAccount> accountList = find(users, "manage-users.list", JList.class);
          JLabel accountLabel =
              (JLabel)
                  accountList
                      .getCellRenderer()
                      .getListCellRendererComponent(accountList, account, 0, false, false);
          assertEquals(null, accountLabel.getClientProperty(BasicHTML.propertyKey));
          assertTrue(accountLabel.getText().startsWith("&lt;html&gt;"));
        });
  }

  @Test
  @SuppressWarnings("unchecked")
  void replacingCustomerSnapshotUpdatesTheVisibleListAfterSave() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var original =
              new CustomerProfile(
                  1,
                  1,
                  new PersonalDetails("Avery", "Morgan", "avery@example.test", null),
                  ProfileStatus.ACTIVE,
                  Instant.parse("2026-11-21T10:00:00Z"),
                  0);
          var updated =
              new CustomerProfile(
                  1,
                  1,
                  new PersonalDetails("Avery-Jane", "Morgan", "avery@example.test", null),
                  ProfileStatus.ACTIVE,
                  Instant.parse("2026-11-21T10:00:00Z"),
                  1);
          var customers =
              new CustomersPanel(() -> {}, ignored -> {}, ignored -> {}, () -> {}, ignored -> {});
          customers.showCustomers(List.of(original));
          customers.showCustomer(updated);

          JList<CustomerProfile> customerList = find(customers, "customers.list", JList.class);
          assertEquals(updated, customerList.getModel().getElementAt(0));
        });
  }

  private static <T extends JComponent> T find(JComponent root, String name, Class<T> type) {
    if (name.equals(root.getName()) && type.isInstance(root)) {
      return type.cast(root);
    }
    for (java.awt.Component child : root.getComponents()) {
      if (child instanceof JComponent component) {
        try {
          return find(component, name, type);
        } catch (IllegalArgumentException ignored) {
          // Continue through siblings until the named field is found.
        }
      }
    }
    throw new IllegalArgumentException("Component not found: " + name);
  }
}
