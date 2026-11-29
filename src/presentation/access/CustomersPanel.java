package presentation.access;

import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import java.awt.BorderLayout;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/** Simple customer list and profile editor for authorized staff. */
public final class CustomersPanel extends JPanel {
  private final DefaultListModel<CustomerProfile> model = new DefaultListModel<>();
  private final JList<CustomerProfile> customers = new JList<>(model);
  private final PersonalDetailsForm personalDetails = new PersonalDetailsForm("customers", 24);
  private final JButton refresh = new JButton("Refresh customers");
  private final JButton save = new JButton("Save customer");
  private final JButton addCustomer = new JButton("Create customer");
  private final JLabel status = new JLabel(" ");
  private final Runnable onReload;
  private final LongConsumer onSelect;
  private final Consumer<CustomerProfileEdit> onSave;
  private final Runnable onAssistedRegistration;
  private final Consumer<Throwable> onInvalid;
  private CustomerProfile selected;
  private boolean busy;

  public CustomersPanel(
      Runnable onReload,
      LongConsumer onSelect,
      Consumer<CustomerProfileEdit> onSave,
      Runnable onAssistedRegistration,
      Consumer<Throwable> onInvalid) {
    this.onReload = Objects.requireNonNull(onReload, "onReload");
    this.onSelect = Objects.requireNonNull(onSelect, "onSelect");
    this.onSave = Objects.requireNonNull(onSave, "onSave");
    this.onAssistedRegistration =
        Objects.requireNonNull(onAssistedRegistration, "onAssistedRegistration");
    this.onInvalid = Objects.requireNonNull(onInvalid, "onInvalid");
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
    customers.setName("customers.list");
    customers.setCellRenderer(
        (list, value, index, isSelected, cellHasFocus) -> {
          JLabel label =
              new JLabel(
                  LiteralText.escapeForSwingHtml(
                      value.details().firstName() + " " + value.details().lastName()));
          label.setOpaque(true);
          if (isSelected) {
            label.setBackground(list.getSelectionBackground());
            label.setForeground(list.getSelectionForeground());
          }
          return label;
        });
    add(new JScrollPane(customers), BorderLayout.WEST);

    JPanel details = new JPanel(new BorderLayout(6, 6));
    details.add(personalDetails, BorderLayout.CENTER);
    refresh.setName("customers.refresh");
    save.setName("customers.save");
    addCustomer.setName("customers.add");
    status.setName("customers.status");
    JPanel actions = new JPanel();
    actions.add(refresh);
    actions.add(save);
    actions.add(addCustomer);
    JPanel footer = new JPanel(new BorderLayout(6, 6));
    footer.add(actions, BorderLayout.NORTH);
    footer.add(status, BorderLayout.SOUTH);
    details.add(footer, BorderLayout.SOUTH);
    add(details, BorderLayout.CENTER);

    refresh.addActionListener(event -> onReload.run());
    addCustomer.addActionListener(event -> onAssistedRegistration.run());
    customers.addListSelectionListener(
        event -> {
          if (!event.getValueIsAdjusting()) {
            selected = customers.getSelectedValue();
            if (selected != null) {
              display(selected);
              onSelect.accept(selected.customerId());
            }
          }
        });
    save.addActionListener(event -> saveProfile());
    setBusy(false);
  }

  public void showCustomers(List<CustomerProfile> profiles) {
    model.clear();
    for (CustomerProfile profile : profiles) {
      model.addElement(profile);
    }
    selected = null;
    customers.clearSelection();
    clearDetails();
  }

  public void showCustomer(CustomerProfile profile) {
    CustomerProfile snapshot = Objects.requireNonNull(profile, "profile");
    for (int index = 0; index < model.size(); index++) {
      if (model.get(index).customerId() == snapshot.customerId()) {
        model.set(index, snapshot);
        break;
      }
    }
    display(snapshot);
  }

  public void setBusy(boolean busy) {
    this.busy = busy;
    refresh.setEnabled(!busy);
    addCustomer.setEnabled(!busy);
    customers.setEnabled(!busy);
    updateEditorState();
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  private void display(CustomerProfile profile) {
    selected = profile;
    personalDetails.display(profile.details());
    status.setText(" ");
    updateEditorState();
  }

  private void saveProfile() {
    if (selected == null || busy) {
      return;
    }
    final PersonalDetails details;
    try {
      details = personalDetails.readDetails();
    } catch (RuntimeException exception) {
      onInvalid.accept(exception);
      return;
    }
    onSave.accept(new CustomerProfileEdit(selected.customerId(), selected.version(), details));
  }

  private void clearDetails() {
    personalDetails.clear();
    updateEditorState();
  }

  private void updateEditorState() {
    boolean editable = selected != null && !busy;
    personalDetails.setEditable(editable);
    save.setEnabled(editable);
  }
}
