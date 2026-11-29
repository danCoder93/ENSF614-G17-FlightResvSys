package business.application.promotion;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import business.domain.customer.CustomerProfile;
import business.domain.customer.ProfileStatus;
import business.domain.promotion.MonthlyPromotionSelection;
import business.domain.promotion.Promotion;
import business.domain.promotion.PromotionDelivery;
import business.interfaces.access.CurrentSession;
import business.interfaces.persistence.PersistenceFailure;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.promotion.PromotionRepositoryScope;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.random.RandomGenerator;

/** Coordinates shared monthly selection and customer-specific display delivery. */
public final class PromotionService {
  private final TransactionBoundary<PromotionRepositoryScope> transactions;
  private final CurrentSession session;
  private final Clock clock;
  private final RandomGenerator random;
  private final Object issuer = new Object();
  private final Object stateLock = new Object();
  private final Map<CustomerMonth, PendingPromotion> pendingByCustomerMonth = new HashMap<>();
  private final Set<CustomerMonth> shownInProcess = new HashSet<>();

  public PromotionService(
      TransactionBoundary<PromotionRepositoryScope> transactions,
      CurrentSession session,
      Clock clock,
      RandomGenerator random) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.session = Objects.requireNonNull(session, "session");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.random = Objects.requireNonNull(random, "random");
  }

  /**
   * Ensures a selection exists for the current local calendar month, if eligible content exists.
   */
  public void selectionCheck() {
    ZonedDateTime now = clock.instant().atZone(clock.getZone());
    selectionFor(now, YearMonth.from(now));
  }

  /** Returns a service-issued presentation handle for the current customer when one is due. */
  public Optional<PendingPromotion> pendingForCurrentCustomer(long sessionGeneration) {
    AuthenticatedPrincipal actor = session.principal().orElse(null);
    if (actor == null
        || actor.role() != UserRole.CUSTOMER
        || !session.isCurrent(sessionGeneration, actor)) {
      return Optional.empty();
    }

    ZonedDateTime now = clock.instant().atZone(clock.getZone());
    YearMonth month = YearMonth.from(now);
    Optional<MonthlyPromotionSelection> selection = selectionFor(now, month);
    if (selection.isEmpty()) {
      return Optional.empty();
    }

    CustomerDeliveryState deliveryState = customerDeliveryState(actor.accountId(), month);
    CustomerProfile customer = deliveryState.customer();
    if (customer.profileStatus() != ProfileStatus.ACTIVE) {
      throw customerProfileUnavailable();
    }
    if (deliveryState.receiptExists()) {
      return Optional.empty();
    }

    CustomerMonth key = new CustomerMonth(customer.customerId(), month);
    synchronized (stateLock) {
      if (shownInProcess.contains(key)) {
        return Optional.empty();
      }
      PendingPromotion existing = pendingByCustomerMonth.get(key);
      if (existing != null && existing.sessionGeneration() == sessionGeneration) {
        return Optional.of(existing);
      }
    }

    if (!isSameCustomerSession(actor, sessionGeneration)) {
      return Optional.empty();
    }

    MonthlyPromotionSelection chosen = selection.orElseThrow();
    CustomerMonth customerMonth = new CustomerMonth(customer.customerId(), month);
    synchronized (stateLock) {
      if (shownInProcess.contains(customerMonth)
          || !isSameCustomerSession(actor, sessionGeneration)) {
        return Optional.empty();
      }
      PendingPromotion existing = pendingByCustomerMonth.get(customerMonth);
      if (existing != null && existing.sessionGeneration() == sessionGeneration) {
        return Optional.of(existing);
      }
      PendingPromotion pending =
          new PendingPromotion(
              issuer,
              actor.accountId(),
              customer.customerId(),
              sessionGeneration,
              month,
              chosen.promotion());
      pendingByCustomerMonth.put(customerMonth, pending);
      return Optional.of(pending);
    }
  }

  /** Checks whether an issued pending handle still matches the current session and local month. */
  public boolean canPresent(PendingPromotion pending) {
    if (pending == null || pending.issuer != issuer) {
      return false;
    }
    if (!isCurrent(pending.accountId, pending.sessionGeneration)
        || !YearMonth.from(clock.instant().atZone(clock.getZone())).equals(pending.month)) {
      return false;
    }
    synchronized (stateLock) {
      CustomerMonth key = new CustomerMonth(pending.customerId, pending.month);
      return pendingByCustomerMonth.get(key) == pending && !shownInProcess.contains(key);
    }
  }

  /** Captures a trusted delivery exactly once when the presentation is actually visible. */
  public Optional<Delivery> markPresented(PendingPromotion pending) {
    if (!canPresent(pending)) {
      return Optional.empty();
    }
    Instant displayedAtUtc = clock.instant();
    if (!YearMonth.from(displayedAtUtc.atZone(clock.getZone())).equals(pending.month)) {
      return Optional.empty();
    }
    CustomerMonth key = new CustomerMonth(pending.customerId, pending.month);
    synchronized (stateLock) {
      if (pendingByCustomerMonth.get(key) != pending
          || shownInProcess.contains(key)
          || !isCurrent(pending.accountId, pending.sessionGeneration)) {
        return Optional.empty();
      }
      shownInProcess.add(key);
      pendingByCustomerMonth.remove(key);
      return Optional.of(
          new Delivery(
              issuer,
              new PromotionDelivery(
                  pending.accountId,
                  pending.customerId,
                  pending.month,
                  pending.sessionGeneration,
                  displayedAtUtc)));
    }
  }

  /** Persists a delivery issued by this service, regardless of the current login session. */
  public void persistDelivery(Delivery delivery) {
    if (delivery == null || delivery.issuer != issuer) {
      throw new IllegalArgumentException("Delivery must be issued by this PromotionService");
    }
    transactions.execute(
        scope -> {
          scope.receipts().insert(delivery.persistenceValue);
          return null;
        });
  }

  private Optional<MonthlyPromotionSelection> selectionFor(
      ZonedDateTime localNow, YearMonth month) {
    Instant selectedAtUtc = localNow.toInstant();
    LocalDate selectionDate = localNow.toLocalDate();
    try {
      return transactions.execute(
          scope -> {
            Optional<MonthlyPromotionSelection> existing = scope.selections().find(month);
            if (existing.isPresent()) {
              return existing;
            }
            var eligible = scope.promotions().findEligible(selectionDate);
            if (eligible.isEmpty()) {
              return Optional.empty();
            }
            Promotion selected = eligible.get(random.nextInt(eligible.size()));
            MonthlyPromotionSelection newSelection =
                new MonthlyPromotionSelection(month, selected, selectedAtUtc);
            scope.selections().insert(newSelection);
            return scope.selections().find(month);
          });
    } catch (PersistenceFailure insertFailure) {
      Optional<MonthlyPromotionSelection> winner;
      try {
        winner = transactions.execute(scope -> scope.selections().find(month));
      } catch (RuntimeException lookupFailure) {
        insertFailure.addSuppressed(lookupFailure);
        throw insertFailure;
      }
      if (winner.isPresent()) {
        return winner;
      }
      throw insertFailure;
    }
  }

  private CustomerDeliveryState customerDeliveryState(long accountId, YearMonth month) {
    return transactions.execute(
        scope -> {
          CustomerProfile customer =
              scope
                  .customers()
                  .findByAccountId(accountId)
                  .orElseThrow(PromotionService::customerProfileUnavailable);
          return new CustomerDeliveryState(
              customer, scope.receipts().exists(customer.customerId(), month));
        });
  }

  private boolean isSameCustomerSession(AuthenticatedPrincipal expected, long generation) {
    return session.isCurrent(generation, expected);
  }

  private boolean isCurrent(long accountId, long generation) {
    return session.isCurrent(generation, new AuthenticatedPrincipal(accountId, UserRole.CUSTOMER));
  }

  private static AccessFailure customerProfileUnavailable() {
    return new AccessFailure(
        AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
        null,
        "The customer profile required for promotions is unavailable.");
  }

  private record CustomerDeliveryState(CustomerProfile customer, boolean receiptExists) {}

  /** Pending view data that only its issuing service may authorize for presentation. */
  public static final class PendingPromotion {
    private final Object issuer;
    private final long accountId;
    private final long customerId;
    private final long sessionGeneration;
    private final YearMonth month;
    private final Promotion promotion;

    private PendingPromotion(
        Object issuer,
        long accountId,
        long customerId,
        long sessionGeneration,
        YearMonth month,
        Promotion promotion) {
      this.issuer = issuer;
      this.accountId = accountId;
      this.customerId = customerId;
      this.sessionGeneration = sessionGeneration;
      this.month = month;
      this.promotion = promotion;
    }

    public long promotionId() {
      return promotion.promotionId();
    }

    public String title() {
      return promotion.title();
    }

    public String message() {
      return promotion.message();
    }

    public YearMonth month() {
      return month;
    }

    public long sessionGeneration() {
      return sessionGeneration;
    }
  }

  /** Service-issued receipt event bound to the actual customer, month, and visible instant. */
  public static final class Delivery {
    private final Object issuer;
    private final PromotionDelivery persistenceValue;

    private Delivery(Object issuer, PromotionDelivery persistenceValue) {
      this.issuer = issuer;
      this.persistenceValue = persistenceValue;
    }

    public long customerId() {
      return persistenceValue.customerId();
    }

    public YearMonth month() {
      return persistenceValue.month();
    }
  }

  private record CustomerMonth(long customerId, YearMonth month) {}
}
