package presentation.access;

import business.domain.account.UserAccount;
import business.domain.account.UserRole;
import java.awt.BorderLayout;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultComboBoxModel;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

/** Administrator account list with only allowed higher-role choices. */
public final class ManageUsersPanel extends JPanel {
  private final DefaultListModel<UserAccount> model = new DefaultListModel<>();
  private final JList<UserAccount> accounts = new JList<>(model);
  private final JComboBox<UserRole> role = new JComboBox<>();
  private final JButton refresh = new JButton("Refresh accounts");
  private final JButton promote = new JButton("Assign role");
  private final JLabel status = new JLabel(" ");
  private final Runnable onReload;
  private final Consumer<PromotionRequest> onPromote;
  private final Consumer<Throwable> onError;

  public ManageUsersPanel(
      Runnable onReload, Consumer<PromotionRequest> onPromote, Consumer<Throwable> onError) {
    this.onReload = Objects.requireNonNull(onReload, "onReload");
    this.onPromote = Objects.requireNonNull(onPromote, "onPromote");
    this.onError = Objects.requireNonNull(onError, "onError");
    setLayout(new BorderLayout(10, 10));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
    accounts.setName("manage-users.list");
    accounts.setCellRenderer(
        (list, value, index, isSelected, cellHasFocus) -> {
          JLabel label =
              new JLabel(
                  LiteralText.escapeForSwingHtml(value.emailNormalized() + " — " + value.role()));
          label.setOpaque(true);
          if (isSelected) {
            label.setBackground(list.getSelectionBackground());
            label.setForeground(list.getSelectionForeground());
          }
          return label;
        });
    add(new JScrollPane(accounts), BorderLayout.CENTER);
    JPanel actions = new JPanel();
    role.setName("manage-users.role");
    refresh.setName("manage-users.refresh");
    promote.setName("manage-users.promote");
    status.setName("manage-users.status");
    actions.add(role);
    actions.add(promote);
    actions.add(refresh);
    actions.add(status);
    add(actions, BorderLayout.SOUTH);
    accounts.addListSelectionListener(event -> refreshRoleChoices());
    refresh.addActionListener(event -> onReload.run());
    promote.addActionListener(event -> promoteSelected());
    setBusy(false);
  }

  public void showAccounts(List<UserAccount> users) {
    model.clear();
    for (UserAccount account : users) {
      model.addElement(account);
    }
    refreshRoleChoices();
  }

  public void setBusy(boolean busy) {
    accounts.setEnabled(!busy);
    role.setEnabled(!busy && role.getItemCount() > 0);
    refresh.setEnabled(!busy);
    promote.setEnabled(
        !busy && accounts.getSelectedValue() != null && role.getSelectedItem() != null);
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  private void refreshRoleChoices() {
    UserAccount selected = accounts.getSelectedValue();
    DefaultComboBoxModel<UserRole> choices = new DefaultComboBoxModel<>();
    if (selected != null) {
      for (UserRole target : selected.role().promotionTargets()) {
        choices.addElement(target);
      }
    }
    role.setModel(choices);
    promote.setEnabled(selected != null && choices.getSize() > 0);
  }

  private void promoteSelected() {
    UserAccount selected = accounts.getSelectedValue();
    Object target = role.getSelectedItem();
    if (selected != null && target instanceof UserRole targetRole) {
      try {
        onPromote.accept(
            new PromotionRequest(selected.accountId(), selected.version(), targetRole));
      } catch (RuntimeException exception) {
        onError.accept(exception);
      }
    }
  }

  public record PromotionRequest(long accountId, long expectedVersion, UserRole targetRole) {}
}
