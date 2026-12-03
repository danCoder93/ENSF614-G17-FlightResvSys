package presentation.flight;

import business.domain.access.AccessFailure;
import business.domain.flight.AirportOption;
import business.domain.flight.RouteCreateCommand;
import business.domain.flight.RouteOption;
import business.domain.flight.RouteUpdateCommand;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTextField;

/** Modal dialog for adding a route or updating an existing route's distance. */
public final class RouteDialog extends JDialog {
  private static final Color ERROR_COLOR = new Color(180, 35, 24);

  private final JTextField distanceKmField =
      textField("route-dialog.distance", "Optional whole km (e.g. 1250)");
  private final JLabel errorLabel = new JLabel(" ");
  private RouteCreateCommand createResult;
  private RouteUpdateCommand updateResult;

  private RouteDialog(Frame owner, List<AirportOption> airports) {
    super(owner, "Add Route", true);
    AirportOption[] items = airports.toArray(AirportOption[]::new);
    JComboBox<AirportOption> originBox = new JComboBox<>(items);
    JComboBox<AirportOption> destinationBox = new JComboBox<>(items);
    originBox.setName("route-dialog.origin");
    destinationBox.setName("route-dialog.destination");
    AirportRenderer renderer = new AirportRenderer();
    originBox.setRenderer(renderer);
    destinationBox.setRenderer(renderer);
    if (items.length > 1) {
      destinationBox.setSelectedIndex(1);
    }

    JPanel form = new JPanel(new GridBagLayout());
    form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
    addRow(form, 0, new JLabel("Origin airport"), originBox);
    addRow(form, 1, new JLabel("Destination airport"), destinationBox);
    addRow(form, 2, new JLabel("Distance (km, optional)"), distanceKmField);

    buildChrome(
        owner,
        form,
        "Create route",
        () -> {
          AirportOption origin = (AirportOption) originBox.getSelectedItem();
          AirportOption destination = (AirportOption) destinationBox.getSelectedItem();
          createResult =
              parseCreateCommand(
                  origin == null ? null : origin.airportCode(),
                  destination == null ? null : destination.airportCode(),
                  distanceKmField.getText());
          dispose();
        });
  }

  private RouteDialog(Frame owner, RouteOption existing) {
    super(owner, "Edit Route Distance", true);
    if (existing.distanceMeters() != null) {
      distanceKmField.setText(Long.toString(Math.round(existing.distanceMeters() / 1000.0)));
    }
    JLabel routeLabel =
        new JLabel(
            existing.originCode()
                + " ("
                + existing.originName()
                + ") -> "
                + existing.destinationCode()
                + " ("
                + existing.destinationName()
                + ")");
    routeLabel.putClientProperty("html.disable", Boolean.TRUE);

    JPanel form = new JPanel(new GridBagLayout());
    form.setBorder(BorderFactory.createEmptyBorder(12, 12, 6, 12));
    addRow(form, 0, new JLabel("Route"), routeLabel);
    addRow(form, 1, new JLabel("Distance (km, optional)"), distanceKmField);

    buildChrome(
        owner,
        form,
        "Save distance",
        () -> {
          updateResult =
              parseUpdateCommand(existing.routeId(), distanceKmField.getText(), existing.active());
          dispose();
        });
  }

  public static Optional<RouteCreateCommand> showCreate(Frame owner, List<AirportOption> airports) {
    Objects.requireNonNull(airports, "airports");
    RouteDialog dialog = new RouteDialog(owner, airports);
    dialog.setVisible(true);
    return Optional.ofNullable(dialog.createResult);
  }

  public static Optional<RouteUpdateCommand> showEditDistance(Frame owner, RouteOption existing) {
    Objects.requireNonNull(existing, "existing");
    RouteDialog dialog = new RouteDialog(owner, existing);
    dialog.setVisible(true);
    return Optional.ofNullable(dialog.updateResult);
  }

  static RouteCreateCommand parseCreateCommand(
      String originCode, String destinationCode, String distanceKmText) {
    return new RouteCreateCommand(originCode, destinationCode, parseDistanceMeters(distanceKmText));
  }

  static RouteUpdateCommand parseUpdateCommand(
      long routeId, String distanceKmText, boolean active) {
    return new RouteUpdateCommand(routeId, parseDistanceMeters(distanceKmText), active);
  }

  static Long parseDistanceMeters(String distanceKmText) {
    if (distanceKmText == null || distanceKmText.trim().isEmpty()) {
      return null;
    }
    final long kilometers;
    try {
      kilometers = Long.parseLong(distanceKmText.trim());
    } catch (NumberFormatException exception) {
      throw new AccessFailure(
          AccessFailure.Code.VALIDATION,
          "distance",
          "Distance must be a positive whole number of kilometers (or blank).");
    }
    if (kilometers <= 0) {
      throw new AccessFailure(
          AccessFailure.Code.VALIDATION,
          "distance",
          "Distance must be a positive whole number of kilometers (or blank).");
    }
    try {
      return Math.multiplyExact(kilometers, 1000L);
    } catch (ArithmeticException exception) {
      throw new AccessFailure(AccessFailure.Code.VALIDATION, "distance", "Distance is too large.");
    }
  }

  private void buildChrome(Frame owner, JPanel form, String submitText, Runnable submitAction) {
    errorLabel.setName("route-dialog.error");
    errorLabel.setForeground(ERROR_COLOR);
    errorLabel.putClientProperty("html.disable", Boolean.TRUE);

    JButton submit = new JButton(submitText);
    submit.setName("route-dialog.submit");
    submit.addActionListener(
        event -> {
          try {
            submitAction.run();
          } catch (AccessFailure failure) {
            errorLabel.setText(failure.getMessage());
          }
        });

    JButton cancel = new JButton("Cancel");
    cancel.setName("route-dialog.cancel");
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

  private static final class AirportRenderer extends DefaultListCellRenderer {
    @Override
    public Component getListCellRendererComponent(
        JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
      String text =
          value instanceof AirportOption airport
              ? airport.airportCode() + " - " + airport.displayName()
              : "";
      Component component =
          super.getListCellRendererComponent(list, text, index, isSelected, cellHasFocus);
      if (component instanceof JComponent jComponent) {
        jComponent.putClientProperty("html.disable", Boolean.TRUE);
      }
      return component;
    }
  }
}
