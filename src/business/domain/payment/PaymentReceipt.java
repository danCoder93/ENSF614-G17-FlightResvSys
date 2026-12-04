package business.domain.payment;

import business.domain.reservation.Reservation;

/** Result of a finished payment attempt, with the reservation as it now stands. */
public record PaymentReceipt(PaymentRecord payment, Reservation reservation, String message) {
  public boolean approved() {
    return payment.status() == PaymentRecord.Status.SUCCEEDED;
  }
}
