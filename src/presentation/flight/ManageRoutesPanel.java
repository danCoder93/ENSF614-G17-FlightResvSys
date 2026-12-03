package presentation.flight;

import business.domain.flight.RouteOption;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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

/** Administrator-only route management table and actions. */
public final class ManageRoutesPanel extends JPanel {
  private static final String[] COLUMNS = {"Origin", "Destination", "Distance", "Status"};

  private final DefaultTableModel model =
      new DefaultTableModel(COLUMNS, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
          return false;
        }
      };
  private final JTable table = new JTable(model);
  private final JButton addRoute = new JButton("Add route");
  private final JButton editDistance = new JButton("Edit distance");
  private final JButton toggleStatus = new JButton("Retire");
  private final JButton refresh = new JButton("Refresh routes");
  private final JLabel status = new JLabel(" ");
  private final Runnable onReload;
  private final Runnable onAddRoute;
  private final Consumer<RouteOption> onEditRoute;
  private final Consumer<RouteOption> onToggleRouteStatus;
  private final List<RouteOption> displayedRoutes = new ArrayList<>();
  private boolean busy;

  public ManageRoutesPanel(
      Runnable onReload,
      Runnable onAddRoute,
      Consumer<RouteOption> onEditRoute,
      Consumer<RouteOption> onToggleRouteStatus) {
    this.onReload = Objects.requireNonNull(onReload, "onReload");
    this.onAddRoute = Objects.requireNonNull(onAddRoute, "onAddRoute");
    this.onEditRoute = Objects.requireNonNull(onEditRoute, "onEditRoute");
    this.onToggleRouteStatus = Objects.requireNonNull(onToggleRouteStatus, "onToggleRouteStatus");
    setLayout(new BorderLayout(12, 12));
    setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

    table.setName("manage-routes.table");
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

    addRoute.setName("manage-routes.add");
    editDistance.setName("manage-routes.edit");
    toggleStatus.setName("manage-routes.toggle-status");
    refresh.setName("manage-routes.refresh");
    status.setName("manage-routes.status");

    addRoute.addActionListener(event -> this.onAddRoute.run());
    editDistance.addActionListener(
        event -> {
          RouteOption selected = selectedRoute();
          if (selected != null && !busy) {
            this.onEditRoute.accept(selected);
          }
        });
    toggleStatus.addActionListener(
        event -> {
          RouteOption selected = selectedRoute();
          if (selected != null && !busy) {
            this.onToggleRouteStatus.accept(selected);
          }
        });
    refresh.addActionListener(event -> this.onReload.run());

    JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
    actions.add(addRoute);
    actions.add(editDistance);
    actions.add(toggleStatus);
    actions.add(refresh);

    JPanel footer = new JPanel(new BorderLayout(6, 6));
    footer.add(actions, BorderLayout.EAST);
    footer.add(status, BorderLayout.CENTER);
    add(footer, BorderLayout.SOUTH);

    setBusy(false);
  }

  public void showRoutes(List<RouteOption> routes) {
    Objects.requireNonNull(routes, "routes");
    displayedRoutes.clear();
    displayedRoutes.addAll(routes);
    model.setRowCount(0);
    for (RouteOption route : routes) {
      model.addRow(
          new Object[] {
            route.originCode() + " - " + route.originName(),
            route.destinationCode() + " - " + route.destinationName(),
            formatDistance(route.distanceMeters()),
            route.active() ? "Active" : "Retired"
          });
    }
    table.clearSelection();
    updateActionStates();
    if (routes.isEmpty()) {
      setStatus("No routes configured.");
    } else if (routes.size() == 1) {
      setStatus("Showing 1 route.");
    } else {
      setStatus("Showing " + routes.size() + " routes.");
    }
  }

  public void setBusy(boolean busy) {
    this.busy = busy;
    addRoute.setEnabled(!busy);
    refresh.setEnabled(!busy);
    table.setEnabled(!busy);
    updateActionStates();
  }

  public void setStatus(String message) {
    status.setText(message == null || message.isBlank() ? " " : message);
  }

  private RouteOption selectedRoute() {
    int row = table.getSelectedRow();
    return row < 0 || row >= displayedRoutes.size() ? null : displayedRoutes.get(row);
  }

  private void updateActionStates() {
    RouteOption selected = selectedRoute();
    boolean hasSelection = !busy && selected != null;
    editDistance.setEnabled(hasSelection);
    toggleStatus.setEnabled(hasSelection);
    toggleStatus.setText(selected != null && !selected.active() ? "Reactivate" : "Retire");
  }

  static String formatDistance(Long distanceMeters) {
    if (distanceMeters == null) {
      return "-";
    }
    long kilometers = Math.round(distanceMeters / 1000.0);
    return String.format(Locale.ROOT, "%,d km", kilometers);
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
