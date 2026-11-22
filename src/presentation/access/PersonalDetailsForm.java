package presentation.access;

import business.domain.customer.PersonalDetails;
import java.awt.GridLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** Shared editor for the personal fields of a customer profile. */
final class PersonalDetailsForm extends JPanel {
  private final JTextField firstName;
  private final JTextField lastName;
  private final JTextField contactEmail;
  private final JTextField phone;

  PersonalDetailsForm(String namePrefix, int columns) {
    super(new GridLayout(0, 2, 6, 6));
    firstName = field(namePrefix + ".first-name", columns);
    lastName = field(namePrefix + ".last-name", columns);
    contactEmail = field(namePrefix + ".contact-email", columns);
    phone = field(namePrefix + ".phone", columns);
    add(new JLabel("First name"));
    add(firstName);
    add(new JLabel("Last name"));
    add(lastName);
    add(new JLabel("Contact email"));
    add(contactEmail);
    add(new JLabel("Phone (optional)"));
    add(phone);
    setEditable(false);
  }

  void display(PersonalDetails details) {
    firstName.setText(details.firstName());
    lastName.setText(details.lastName());
    contactEmail.setText(details.contactEmail());
    phone.setText(details.phone() == null ? "" : details.phone());
  }

  void clear() {
    firstName.setText("");
    lastName.setText("");
    contactEmail.setText("");
    phone.setText("");
  }

  PersonalDetails readDetails() {
    return new PersonalDetails(
        firstName.getText(), lastName.getText(), contactEmail.getText(), phone.getText());
  }

  void setEditable(boolean editable) {
    firstName.setEditable(editable);
    lastName.setEditable(editable);
    contactEmail.setEditable(editable);
    phone.setEditable(editable);
  }

  private static JTextField field(String name, int columns) {
    JTextField field = new JTextField(columns);
    field.setName(name);
    return field;
  }
}

record CustomerProfileEdit(long customerId, long expectedVersion, PersonalDetails details) {}
