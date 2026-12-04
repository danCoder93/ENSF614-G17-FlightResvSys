package presentation.reservation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import business.domain.account.UserRole;
import business.domain.reservation.Reservation;
import java.awt.Component;
import java.awt.Container;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.swing.JButton;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class PaymentActionsTest {
  @Test
  void payActionIsCustomerOnlyAndOptional() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          assertNotNull(find(panel(UserRole.CUSTOMER, new ArrayList<>()), "reservations.pay"));
          assertNull(find(panel(UserRole.FLIGHT_AGENT, new ArrayList<>()), "reservations.pay"));
          var withoutPayment =
              new ReservationsPanel(
                  UserRole.CUSTOMER, () -> {}, ignored -> {}, ignored -> {}, ignored -> {});
          assertNull(find(withoutPayment, "reservations.pay"));
        });
  }

  @Test
  void payIsEnabledOnlyForUpcomingPendingBookingsAndReportsSelection() throws Exception {
    SwingUtilities.invokeAndWait(
        () -> {
          var paid = new ArrayList<Reservation>();
          var customer = panel(UserRole.CUSTOMER, paid);
          var pending = booking(1, Reservation.Status.PENDING_PAYMENT, 86400);
          var confirmed = booking(2, Reservation.Status.CONFIRMED, 86400);
          var cancelled = booking(3, Reservation.Status.CANCELLED, 86400);
          var departed = booking(4, Reservation.Status.PENDING_PAYMENT, -86400);
          customer.showReservations(List.of(pending, confirmed, cancelled, departed));
          var table = (JTable) find(customer, "reservations.table");
          var pay = (JButton) find(customer, "reservations.pay");
          assertFalse(pay.isEnabled());
          for (int row = 0; row < 4; row++) {
            table.setRowSelectionInterval(row, row);
            long id = ((String) table.getValueAt(row, 0)).equals("FR-1") ? 1 : -1;
            assertEquals(id == 1, pay.isEnabled(), "row " + row);
          }
          table.setRowSelectionInterval(0, 0);
          customer.setBusy(true);
          assertFalse(pay.isEnabled());
          customer.setBusy(false);
          pay.doClick();
          assertEquals(List.of(pending), paid);
        });
  }

  @Test
  void expiryMustBeMonthAndTwoDigitYear() {
    assertEquals(Optional.of(YearMonth.of(2031, 4)), PaymentDialog.parseExpiry(" 04/31 "));
    assertEquals(Optional.empty(), PaymentDialog.parseExpiry("13/31"));
    assertEquals(Optional.empty(), PaymentDialog.parseExpiry("4/2031"));
    assertEquals(Optional.empty(), PaymentDialog.parseExpiry(""));
    assertEquals(Optional.empty(), PaymentDialog.parseExpiry(null));
  }

  private static ReservationsPanel panel(UserRole role, List<Reservation> paid) {
    return new ReservationsPanel(
        role, () -> {}, ignored -> {}, ignored -> {}, ignored -> {}, paid::add);
  }

  private static Reservation booking(long id, Reservation.Status status, long departsInSeconds) {
    return new Reservation(
        id,
        1,
        "Example Customer",
        1,
        "FR-" + id,
        status,
        1,
        12345,
        "CAD",
        1,
        "AC 123",
        "YYC",
        "YYZ",
        Instant.now().plusSeconds(departsInSeconds),
        ZoneOffset.UTC,
        Instant.now());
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
