package presentation.flight;

import java.awt.BorderLayout;
import java.util.Objects;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;

/** Admin-only workspace grouping Flights, Routes, and Aircraft management into sub-tabs. */
public final class FlightAdminPanel extends JPanel {
  private final JTabbedPane subTabs = new JTabbedPane();
  private final ManageFlightsPanel flightsPanel;
  private final ManageRoutesPanel routesPanel;
  private final ManageAircraftPanel aircraftPanel;
  private final Runnable onLoadFlights;
  private final Runnable onLoadRoutes;
  private final Runnable onLoadAircraft;

  public FlightAdminPanel(
      ManageFlightsPanel flightsPanel,
      ManageRoutesPanel routesPanel,
      ManageAircraftPanel aircraftPanel,
      Runnable onLoadFlights,
      Runnable onLoadRoutes,
      Runnable onLoadAircraft) {
    this.flightsPanel = Objects.requireNonNull(flightsPanel, "flightsPanel");
    this.routesPanel = Objects.requireNonNull(routesPanel, "routesPanel");
    this.aircraftPanel = Objects.requireNonNull(aircraftPanel, "aircraftPanel");
    this.onLoadFlights = Objects.requireNonNull(onLoadFlights, "onLoadFlights");
    this.onLoadRoutes = Objects.requireNonNull(onLoadRoutes, "onLoadRoutes");
    this.onLoadAircraft = Objects.requireNonNull(onLoadAircraft, "onLoadAircraft");

    setLayout(new BorderLayout());
    subTabs.setName("manage-flights.tabs");
    subTabs.addTab("Flights", flightsPanel);
    subTabs.addTab("Routes", routesPanel);
    subTabs.addTab("Aircraft", aircraftPanel);
    subTabs.addChangeListener(event -> loadSelectedTab());
    add(subTabs, BorderLayout.CENTER);
  }

  public ManageFlightsPanel flightsPanel() {
    return flightsPanel;
  }

  public ManageRoutesPanel routesPanel() {
    return routesPanel;
  }

  public ManageAircraftPanel aircraftPanel() {
    return aircraftPanel;
  }

  public void loadSelectedTab() {
    if (subTabs.getSelectedComponent() == routesPanel) {
      onLoadRoutes.run();
    } else if (subTabs.getSelectedComponent() == aircraftPanel) {
      onLoadAircraft.run();
    } else {
      onLoadFlights.run();
    }
  }

  public void setBusy(boolean busy) {
    subTabs.setEnabled(!busy);
    flightsPanel.setBusy(busy);
    routesPanel.setBusy(busy);
    aircraftPanel.setBusy(busy);
  }
}
