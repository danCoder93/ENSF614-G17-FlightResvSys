package presentation.flight;

import business.domain.flight.AircraftOption;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/** Administrator-only aircraft management table and actions. */
public final class ManageAircraftPanel extends JPanel {
  private static final String[] COLUMNS = {"Model", "Registration", "Capacity", "Status"};

  private final DefaultTableModel model =
      new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
          return false;
        }
      };
  private final JTable table = new JTable(model);
  private final JButton addAircraft = new JButton("Add aircraft");
  private final JButton editAircraft = new JButton("Edit aircraft");
  private final JButton toggleStatus = new JButton("Retire");
  private final JButton refresh = new JButton("Refresh aircraft");
  private final JLabel status = new JLabel(" ");
  private final Runnable onReload;
  private final Runnable onAddAircraft;
  private final Consumer<AircraftOption> onEditAircraft;
  private final Consumer<AircraftOption> onToggleAircraftStatus;
  private final List<AircraftOption> displayedAircraft = new ArrayList<>();
  private boolean busy;

  public ManageAircraftPanel(
      Runnable onReload,
      Runnable onAddAircraft,
      Consumer<AircraftOption> onEditAircraft,
      Consumer<AircraftOption> onToggleAircraftStatus) {
    this.onReload = Objects.requireNonNull(onReload, "onReload");
    this.onAddAircraft = Objects.requireNonNull(onAddAircraft, "onAddAircraft");
    this.onEditAircraft = Objects.requireNonNull(onEditAircraft, "onEditAircraft");
    this.onToggleAircraftStatus =
        Objects.requireNonNull(onToggleAircraftStatus, "onToggleAircraftStatus");
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

    table.setName("manage-aircraft.table");
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setFillsViewportHeight(true);
    table.getTableHeader().setReorderingAllowed(false);
    table.setDefaultRenderer(Object.class, new LiteralCellRenderer());
    table
        .getSelectionModel()
        .addListSelectionListener(
            event -> {
              if (!event.getValueIsAdjusting()) {
                updateActionStates();
              }
            });
    add(new JScrollPane(table), BorderLayout.CENTER);

    addAircraft.setName("manage-aircraft.add");
    editAircraft.setName("manage-aircraft.edit");
    toggleStatus.setName("manage-aircraft.toggle-status");
    refresh.setName("manage-aircraft.refresh");
    status.setName("manage-aircraft.status");

    addAircraft.addActionListener(event -> this.onAddAircraft.run());
    editAircraft.addActionListener(
        event -> {
          AircraftOption selected = selectedAircraft();
          if (selected != null && !busy) {
            this.onEditAircraft.accept(selected);
          }
        });
    toggleStatus.addActionListener(
        event -> {
          AircraftOption selected = selectedAircraft();
          if (selected != null && !busy) {
            this.onToggleAircraftStatus.accept(selected);
          }
        });
    refresh.addActionListener(event -> this.onReload.run());

    JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    actions.add(addAircraft);
    actions.add(editAircraft);
    actions.add(toggleStatus);
    actions.add(refresh);

    JPanel footer = new JPanel(new BorderLayout(6, 6));
    footer.add(actions, BorderLayout.EAST);
    footer.add(status, BorderLayout.CENTER);
    add(footer, BorderLayout.SOUTH);

    setBusy(false);
  }

  public void showAircraft(List<AircraftOption> aircraftList) {
    Objects.requireNonNull(aircraftList, "aircraftList");
    displayedAircraft.clear();
    displayedAircraft.addAll(aircraftList);
    model.setRowCount(0);
    for (AircraftOption aircraft : aircraftList) {
      model.addRow(
          new Object[] {
            aircraft.model(),
            aircraft.registrationCode() == null ? "-" : aircraft.registrationCode(),
            aircraft.capacity() + " seats",
            aircraft.active() ? "Active" : "Retired"
          });
    }
    table.clearSelection();
    updateActionStates();
    if (aircraftList.isEmpty()) {
      setStatus("No aircraft configured.");
    } else if (aircraftList.size() == 1) {
      setStatus("Showing 1 aircraft.");
    } else {
      setStatus("Showing " + aircraftList.size() + " aircraft.");
    }
  }

  public void setBusy(boolean busy) {
    this.busy = busy;
    addAircraft.setEnabled(!busy);
    refresh.setEnabled(!busy);
    table.setEnabled(!busy);
    updateActionStates();
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  private AircraftOption selectedAircraft() {
    int row = table.getSelectedRow();
    return row < 0 || row >= displayedAircraft.size() ? null : displayedAircraft.get(row);
  }

  private void updateActionStates() {
    AircraftOption selected = selectedAircraft();
    boolean hasSelection = !busy && selected != null;
    editAircraft.setEnabled(hasSelection);
    toggleStatus.setEnabled(hasSelection);
    toggleStatus.setText(selected != null && !selected.active() ? "Reactivate" : "Retire");
  }

  private static final class LiteralCellRenderer extends DefaultTableCellRenderer {
    @Override
    public Component getTableCellRendererComponent(
        JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column) {
      Component component =
          super.getTableCellRendererComponent(table, value, isSelected, hasFocus, row, column);
      if (component instanceof JComponent jComponent) {
        jComponent.putClientProperty("html.disable", Boolean.TRUE);
      }
      return component;
    }
  }
}
