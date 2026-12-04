package business.application.payment;

import business.domain.payment.CardDetails;
import business.interfaces.payment.PaymentGateway;
import java.util.Map;

/**
 * Stand-in for a card processor; no money moves and no network is used. Outcomes are deterministic
 * so demonstrations and tests are repeatable: cards ending in 0002 are declined, cards ending in
 * 9995 report insufficient funds, and every other valid card is approved. For example, 4242 4242
 * 4242 4242 succeeds, 4000 0000 0000 0002 is declined and 4000 0000 0000 9995 has insufficient
 * funds.
 */
public final class SimulatedPaymentGateway implements PaymentGateway {
  private static final Map<String, String> DECLINES =
      Map.of(
          "0002", "The card was declined. Try a different card.",
          "9995", "The card has insufficient funds. Try a different card.");

  @Override
  public Outcome authorize(CardDetails card, long amountMinor, String currency, String attemptKey) {
    String decline = DECLINES.get(card.lastFour());
    return decline == null ? Outcome.approve() : Outcome.decline(decline);
  }
}
