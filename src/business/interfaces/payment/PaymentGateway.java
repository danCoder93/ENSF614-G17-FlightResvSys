package business.interfaces.payment;

import business.domain.payment.CardDetails;

/** Boundary to whatever decides whether a charge is approved; swap the simulator for a real one. */
public interface PaymentGateway {
  Outcome authorize(CardDetails card, long amountMinor, String currency, String attemptKey);

  record Outcome(boolean approved, String message) {
    public static Outcome approve() {
      return new Outcome(true, "Payment approved.");
    }

    public static Outcome decline(String message) {
      return new Outcome(false, message);
    }
  }
}
