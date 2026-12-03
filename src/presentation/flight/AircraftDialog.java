package presentation.flight;

import business.domain.access.AccessFailure;
import business.domain.flight.AircraftCreateCommand;
import business.domain.flight.AircraftOption;
import business.domain.flight.AircraftUpdateCommand;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Objects;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** Modal dialog for adding or editing an aircraft record. */
public final class AircraftDialog extends JDialog {
  private static final Color ERROR_COLOR = new Color(180, 35, 24);

  private final JTextField modelField = textField("aircraft-dialog.model", "e.g. Airbus A350-900");
  private final JTextField registrationField =
      textField("aircraft-dialog.registration", "Optional (e.g. C-GFLT)");
  private final JTextField capacityField = textField("aircraft-dialog.capacity", "e.g. 300");
  private final JLabel errorLabel = new JLabel(" ");
  private AircraftCreateCommand createResult;
  private AircraftUpdateCommand updateResult;

  private AircraftDialog(Frame owner, AircraftOption existing) {
    super(owner, existing == null ? "Add Aircraft" : "Edit Aircraft", true);
    if (existing != null) {
      modelField.setText(existing.model());
      registrationField.setText(
          existing.registrationCode() == null ? "" : existing.registrationCode());
      capacityField.setText(Integer.toString(existing.capacity()));
    }

    JPanel form = new JPanel(new GridBagLayout());
    form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
    addRow(form, 0, new JLabel("Model"), modelField);
    addRow(form, 1, new JLabel("Registration (optional)"), registrationField);
    addRow(form, 2, new JLabel("Capacity (seats)"), capacityField);

    errorLabel.setName("aircraft-dialog.error");
    errorLabel.setForeground(ERROR_COLOR);
    errorLabel.putClientProperty("html.disable", Boolean.TRUE);

    JButton submit = new JButton(existing == null ? "Add aircraft" : "Save aircraft");
    submit.setName("aircraft-dialog.submit");
    submit.addActionListener(
        event -> {
          try {
            if (existing == null) {
              createResult =
                  parseCreateCommand(
                      modelField.getText(), registrationField.getText(), capacityField.getText());
            } else {
              updateResult =
                  parseUpdateCommand(
                      existing.aircraftId(),
                      modelField.getText(),
                      registrationField.getText(),
                      capacityField.getText(),
                      existing.active());
            }
            dispose();
          } catch (AccessFailure failure) {
            errorLabel.setText(failure.getMessage());
          }
        });

    JButton cancel = new JButton("Cancel");
    cancel.setName("aircraft-dialog.cancel");
    cancel.addActionListener(event -> dispose());

    JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    buttons.add(cancel);
    buttons.add(submit);

    JPanel footer = new JPanel(new BorderLayout(8, 6));
    footer.setBorder(BorderFactory.createEmptyBorder(0, 12, 12, 12));
    footer.add(errorLabel, BorderLayout.CENTER);
    footer.add(buttons, BorderLayout.SOUTH);

    setLayout(new BorderLayout(8, 8));
    add(form, BorderLayout.CENTER);
    add(footer, BorderLayout.SOUTH);
    getRootPane().setDefaultButton(submit);
    pack();
    setMinimumSize(getSize());
    setLocationRelativeTo(owner);
  }

  public static Optional<AircraftCreateCommand> showCreate(Frame owner) {
    AircraftDialog dialog = new AircraftDialog(owner, null);
    dialog.setVisible(true);
    return Optional.ofNullable(dialog.createResult);
  }

  public static Optional<AircraftUpdateCommand> showEdit(Frame owner, AircraftOption existing) {
    Objects.requireNonNull(existing, "existing");
    AircraftDialog dialog = new AircraftDialog(owner, existing);
    dialog.setVisible(true);
    return Optional.ofNullable(dialog.updateResult);
  }

  static AircraftCreateCommand parseCreateCommand(
      String modelText, String registrationText, String capacityText) {
    return new AircraftCreateCommand(modelText, registrationText, parseCapacity(capacityText));
  }

  static AircraftUpdateCommand parseUpdateCommand(
      long aircraftId,
      String modelText,
      String registrationText,
      String capacityText,
      boolean active) {
    return new AircraftUpdateCommand(
        aircraftId, modelText, registrationText, parseCapacity(capacityText), active);
  }

  private static int parseCapacity(String capacityText) {
    if (capacityText == null || capacityText.trim().isEmpty()) {
      throw new AccessFailure(
          AccessFailure.Code.VALIDATION, "capacity", "Aircraft capacity is required.");
    }
    try {
      int value = Integer.parseInt(capacityText.trim());
      if (value <= 0) {
        throw new AccessFailure(
            AccessFailure.Code.VALIDATION,
            "capacity",
            "Aircraft capacity must be a positive whole number.");
      }
      return value;
    } catch (NumberFormatException exception) {
      throw new AccessFailure(
          AccessFailure.Code.VALIDATION,
          "capacity",
          "Aircraft capacity must be a positive whole number.");
    }
  }

  private static void addRow(JPanel panel, int row, JLabel label, Component field) {
    GridBagConstraints labelConstraints = new GridBagConstraints();
    labelConstraints.gridx = 0;
    labelConstraints.gridy = row;
    labelConstraints.anchor = GridBagConstraints.WEST;
    labelConstraints.insets = new Insets(4, 0, 4, 10);
    panel.add(label, labelConstraints);

    GridBagConstraints fieldConstraints = new GridBagConstraints();
    fieldConstraints.gridx = 1;
    fieldConstraints.gridy = row;
    fieldConstraints.weightx = 1.0;
    fieldConstraints.fill = GridBagConstraints.HORIZONTAL;
    fieldConstraints.insets = new Insets(4, 0, 4, 0);
    panel.add(field, fieldConstraints);
  }

  private static JTextField textField(String name, String placeholder) {
    JTextField field = new JTextField(22);
    field.setName(name);
    field.putClientProperty("JTextField.placeholderText", placeholder);
    return field;
  }
}
