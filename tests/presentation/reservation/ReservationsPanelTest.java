package presentation.reservation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.account.UserRole;
import business.domain.reservation.Reservation;
import java.awt.Component;
import java.awt.Container;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class ReservationsPanelTest {
  @Test
  void roleControlsAndBusyState() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var customer = panel(UserRole.CUSTOMER);
          var agent = panel(UserRole.FLIGHT_AGENT);
          assertNotNull(find(customer, "reservations.cancel"));
          assertNull(find(customer, "reservations.modify"));
          assertNotNull(find(agent, "reservations.modify"));
          assertNull(find(agent, "reservations.cancel"));
          var row =
              new Reservation(
                  1,
                  1,
                  "Example Customer",
                  1,
                  "FR-TEST",
                  Reservation.Status.PENDING_PAYMENT,
                  1,
                  12345,
                  "CAD",
                  1,
                  "AC 123",
                  "YYC",
                  "YYZ",
                  Instant.now().plusSeconds(86400),
                  ZoneOffset.UTC,
                  Instant.now());
          customer.showReservations(List.of(row));
          var table = (JTable) find(customer, "reservations.table");
          var cancel = (JButton) find(customer, "reservations.cancel");
          assertFalse(table.isCellEditable(0, 0));
          assertFalse(cancel.isEnabled());
          table.setRowSelectionInterval(0, 0);
          assertTrue(cancel.isEnabled());
          customer.setBusy(true);
          assertFalse(cancel.isEnabled());
          customer.setBusy(false);
          assertTrue(cancel.isEnabled());
          assertTrue(ReservationsPanel.confirmation(row).contains("CAD 123.45"));
        });
  }

  private static ReservationsPanel panel(UserRole role) {
    return new ReservationsPanel(role, () -> {}, ignored -> {}, ignored -> {}, ignored -> {});
  }

  private static Component find(Container root, String name) {
    for (Component child : root.getComponents()) {
      if (name.equals(child.getName())) return child;
      if (child instanceof Container container) {
        Component found = find(container, name);
        if (found != null) return found;
      }
    }
    return null;
  }
}
