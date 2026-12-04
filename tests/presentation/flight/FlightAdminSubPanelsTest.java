package presentation.flight;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import business.domain.flight.AircraftCreateCommand;
import business.domain.flight.AircraftOption;
import business.domain.flight.AircraftUpdateCommand;
import business.domain.flight.RouteCreateCommand;
import business.domain.flight.RouteOption;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class FlightAdminSubPanelsTest {
  @Test
  void routesPanelDisplaysRoutesTogglesRetireLabelAndRespectsBusyState() throws Exception {
    AtomicInteger reloads = new AtomicInteger();
    AtomicInteger adds = new AtomicInteger();
    List<RouteOption> edited = new ArrayList<>();
    List<RouteOption> toggled = new ArrayList<>();
    RouteOption activeRoute =
        new RouteOption(
            1,
            "YVR",
            "Vancouver International Airport",
            ZoneId.of("America/Vancouver"),
            "YYZ",
            "Toronto Pearson International Airport",
            ZoneId.of("America/Toronto"),
            3_350_000L,
            true);
    RouteOption retiredRoute =
        new RouteOption(
            2,
            "YVR",
            "Vancouver International Airport",
            ZoneId.of("America/Vancouver"),
            "LAX",
            "Los Angeles International Airport",
            ZoneId.of("America/Los_Angeles"),
            null,
            false);

    SwingUtilities.invokeAndWait(
        () -> {
          ManageRoutesPanel panel =
              new ManageRoutesPanel(
                  reloads::incrementAndGet, adds::incrementAndGet, edited::add, toggled::add);
          panel.showRoutes(List.of(activeRoute, retiredRoute));

          JTable table = find(panel, "manage-routes.table", JTable.class);
          assertEquals(2, table.getRowCount());
          assertEquals("3,350 km", table.getValueAt(0, 2));
          assertEquals("Active", table.getValueAt(0, 3));
          assertEquals("-", table.getValueAt(1, 2));
          assertEquals("Retired", table.getValueAt(1, 3));

          AbstractButton edit = find(panel, "manage-routes.edit", AbstractButton.class);
          AbstractButton toggle = find(panel, "manage-routes.toggle-status", AbstractButton.class);
          assertFalse(edit.isEnabled());
          assertFalse(toggle.isEnabled());

          table.setRowSelectionInterval(0, 0);
          assertTrue(edit.isEnabled());
          assertEquals("Retire", toggle.getText());
          edit.doClick();
          toggle.doClick();

          table.setRowSelectionInterval(1, 1);
          assertEquals("Reactivate", toggle.getText());

          assertEquals(List.of(activeRoute), edited);
          assertEquals(List.of(activeRoute), toggled);

          panel.setBusy(true);
          assertFalse(edit.isEnabled());
          assertFalse(toggle.isEnabled());
          panel.setBusy(false);
          assertTrue(edit.isEnabled());
        });
  }

  @Test
  void aircraftPanelDisplaysFleetTogglesStatusLabelAndHostsInFlightAdminPanel() throws Exception {
    AtomicInteger loadFlights = new AtomicInteger();
    AtomicInteger loadRoutes = new AtomicInteger();
    AtomicInteger loadAircraft = new AtomicInteger();
    List<AircraftOption> edited = new ArrayList<>();
    List<AircraftOption> toggled = new ArrayList<>();
    AircraftOption active = new AircraftOption(1, "Boeing 787-9", "DEMO-YVR-YYZ", 296, true);
    AircraftOption retired = new AircraftOption(2, "Airbus A320", null, 180, false);

    SwingUtilities.invokeAndWait(
        () -> {
          ManageFlightsPanel flightsPanel =
              new ManageFlightsPanel(() -> {}, () -> {}, id -> {}, f -> {});
          ManageRoutesPanel routesPanel =
              new ManageRoutesPanel(() -> {}, () -> {}, r -> {}, r -> {});
          ManageAircraftPanel aircraftPanel =
              new ManageAircraftPanel(() -> {}, () -> {}, edited::add, toggled::add);
          aircraftPanel.showAircraft(List.of(active, retired));

          JTable table = find(aircraftPanel, "manage-aircraft.table", JTable.class);
          assertEquals(2, table.getRowCount());
          assertEquals("Boeing 787-9", table.getValueAt(0, 0));
          assertEquals("DEMO-YVR-YYZ", table.getValueAt(0, 1));
          assertEquals("296 seats", table.getValueAt(0, 2));
          assertEquals("-", table.getValueAt(1, 1));
          assertEquals("Retired", table.getValueAt(1, 3));

          AbstractButton edit = find(aircraftPanel, "manage-aircraft.edit", AbstractButton.class);
          AbstractButton toggle =
              find(aircraftPanel, "manage-aircraft.toggle-status", AbstractButton.class);
          table.setRowSelectionInterval(0, 0);
          assertEquals("Retire", toggle.getText());
          edit.doClick();
          toggle.doClick();
          table.setRowSelectionInterval(1, 1);
          assertEquals("Reactivate", toggle.getText());

          assertEquals(List.of(active), edited);
          assertEquals(List.of(active), toggled);

          FlightAdminPanel workspace =
              new FlightAdminPanel(
                  flightsPanel,
                  routesPanel,
                  aircraftPanel,
                  loadFlights::incrementAndGet,
                  loadRoutes::incrementAndGet,
                  loadAircraft::incrementAndGet);
          JTabbedPane subTabs = find(workspace, "manage-flights.tabs", JTabbedPane.class);
          assertEquals(3, subTabs.getTabCount());
          subTabs.setSelectedIndex(1);
          subTabs.setSelectedIndex(2);
          subTabs.setSelectedIndex(0);
          assertEquals(1, loadRoutes.get());
          assertEquals(1, loadAircraft.get());
          assertEquals(1, loadFlights.get());

          workspace.setBusy(true);
          assertFalse(subTabs.isEnabled());
          workspace.setBusy(false);
          assertTrue(subTabs.isEnabled());
        });
  }

  @Test
  void routeAndAircraftDialogsValidateInputsAndConvertUnits() {
    assertNull(RouteDialog.parseDistanceMeters("  "));
    assertEquals(1_740_000L, RouteDialog.parseDistanceMeters("1740"));
    assertThrows(AccessFailure.class, () -> RouteDialog.parseDistanceMeters("0"));
    assertThrows(AccessFailure.class, () -> RouteDialog.parseDistanceMeters("abc"));

    RouteCreateCommand routeCmd = RouteDialog.parseCreateCommand("YVR", "LAX", "1740");
    assertEquals("YVR", routeCmd.originCode());
    assertEquals("LAX", routeCmd.destinationCode());
    assertEquals(1_740_000L, routeCmd.distanceMeters());
    assertThrows(AccessFailure.class, () -> RouteDialog.parseCreateCommand("YVR", "YVR", "500"));

    AircraftCreateCommand createAircraft =
        AircraftDialog.parseCreateCommand("Airbus A350-900", " c-gflt ", "300");
    assertEquals("Airbus A350-900", createAircraft.model());
    assertEquals("C-GFLT", createAircraft.registrationCode());
    assertEquals(300, createAircraft.capacity());

    AircraftUpdateCommand updateAircraft =
        AircraftDialog.parseUpdateCommand(5, "Boeing 737", "", "180", false);
    assertNull(updateAircraft.registrationCode());
    assertFalse(updateAircraft.active());

    assertThrows(
        AccessFailure.class, () -> AircraftDialog.parseCreateCommand("Boeing 737", null, "0"));
    assertThrows(AccessFailure.class, () -> AircraftDialog.parseCreateCommand(" ", null, "180"));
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
          // Continue searching siblings.
        }
      }
    }
    throw new IllegalArgumentException("Component not found: " + name);
  }
}
