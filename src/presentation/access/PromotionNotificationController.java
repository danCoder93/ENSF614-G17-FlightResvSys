package presentation.access;

import business.application.promotion.PromotionService;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import java.time.Clock;
import java.time.YearMonth;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

/** Coordinates customer promotion checks, visible delivery, and retry triggers on the EDT. */
public final class PromotionNotificationController {
  private final PromotionService promotions;
  private final business.interfaces.access.CurrentSession session;
  private final AccessTasks tasks;
  private final PromotionDeliveryQueue deliveries;
  private final Clock clock;
  private final View view;
  private final Consumer<String> status;

  private AccessTasks.State taskState = new AccessTasks.State(false, false);
  private PromotionDeliveryQueue.ReceiptState receiptState =
      new PromotionDeliveryQueue.ReceiptState(0, 0, 0, true);
  private PromotionService.PendingPromotion pendingPresentation;
  private PromotionService.PendingPromotion activeViewPresentation;
  private YearMonth observedMonth;
  private Phase phase = Phase.SUSPENDED;
  private long activeLookupGeneration = -1;
  private boolean checkPending;
  private int failedReceiptCount;

  public PromotionNotificationController(
      PromotionService promotions,
      business.interfaces.access.CurrentSession session,
      AccessTasks tasks,
      PromotionDeliveryQueue deliveries,
      Clock clock,
      View view,
      Consumer<String> status) {
    this.promotions = Objects.requireNonNull(promotions, "promotions");
    this.session = Objects.requireNonNull(session, "session");
    this.tasks = Objects.requireNonNull(tasks, "tasks");
    this.deliveries = Objects.requireNonNull(deliveries, "deliveries");
    this.clock = Objects.requireNonNull(clock, "clock");
    this.view = Objects.requireNonNull(view, "view");
    this.status = Objects.requireNonNull(status, "status");
    tasks.addStateListener(this::onTaskState);
    deliveries.addStateListener(this::onReceiptState);
  }

  /** Called after authenticated navigation and its initial profile load have settled. */
  public void onSessionReady() {
    requireEdt();
    phase = Phase.READY;
    observedMonth = currentMonth();
    deliveries.retryPending();
    requestCheck();
  }

  /** Rechecks after the application window regains focus, including wake from sleep. */
  public void onFocusRegained() {
    requireEdt();
    if (phase == Phase.SUSPENDED) {
      return;
    }
    if (phase == Phase.DEFERRED) {
      phase = Phase.READY;
    }
    observedMonth = currentMonth();
    deliveries.retryPending();
    requestCheck();
  }

  /** Timer trigger; same-month ticks do not query storage or retry failed receipts. */
  public void onMonthTick() {
    requireEdt();
    YearMonth current = currentMonth();
    if (current.equals(observedMonth)) {
      return;
    }
    observedMonth = current;
    if (phase == Phase.SUSPENDED) {
      return;
    }
    deliveries.retryPending();
    requestCheck();
  }

  /** Invalidates session-bound lookups and unshown presentation while retaining issued receipts. */
  public void suspendPresentation() {
    requireEdt();
    boolean displaying = isDisplaying();
    phase = Phase.SUSPENDED;
    checkPending = false;
    activeLookupGeneration = -1;
    pendingPresentation = null;
    if (displaying) {
      activeViewPresentation = null;
      view.close();
    }
  }

  private void requestCheck() {
    if (phase == Phase.SUSPENDED) {
      return;
    }
    Optional<AuthenticatedPrincipal> actor = session.principal();
    if (actor.isEmpty() || actor.orElseThrow().role() != UserRole.CUSTOMER) {
      return;
    }
    checkPending = true;
    advance();
  }

  private void advance() {
    requireEdt();
    if (phase == Phase.SUSPENDED
        || phase == Phase.DEFERRED
        || isDisplaying()
        || phase == Phase.LOOKUP_RUNNING) {
      return;
    }
    if (pendingPresentation != null) {
      if (taskState.busy() || receiptBusy()) {
        return;
      }
      presentPending();
      return;
    }
    if (!checkPending || taskState.busy() || receiptBusy()) {
      return;
    }
    Optional<AuthenticatedPrincipal> actor = session.principal();
    if (actor.isEmpty() || actor.orElseThrow().role() != UserRole.CUSTOMER) {
      checkPending = false;
      return;
    }

    long generation = session.generation();
    YearMonth requestedMonth = currentMonth();
    phase = Phase.LOOKUP_RUNNING;
    activeLookupGeneration = generation;
    checkPending = false;
    boolean accepted =
        tasks.submit(
            generation,
            true,
            () -> promotions.pendingForCurrentCustomer(generation),
            result -> onLookupSucceeded(generation, requestedMonth, result),
            failure -> onLookupFailed(generation, failure),
            () -> {});
    if (!accepted) {
      phase = Phase.READY;
      activeLookupGeneration = -1;
      checkPending = true;
    }
  }

  private void onLookupSucceeded(
      long generation,
      YearMonth requestedMonth,
      Optional<PromotionService.PendingPromotion> result) {
    requireEdt();
    if (phase != Phase.LOOKUP_RUNNING || activeLookupGeneration != generation) {
      return;
    }
    phase = Phase.READY;
    activeLookupGeneration = -1;
    if (!isCurrentCustomerSession(generation)) {
      return;
    }
    if (!requestedMonth.equals(currentMonth())) {
      checkPending = true;
      return;
    }
    result.ifPresent(
        pending -> {
          if (promotions.canPresent(pending)) {
            pendingPresentation = pending;
            phase = Phase.PRESENTATION_PENDING;
          } else {
            checkPending = true;
          }
        });
  }

  private void onLookupFailed(long generation, Throwable failure) {
    requireEdt();
    if (phase != Phase.LOOKUP_RUNNING || activeLookupGeneration != generation) {
      return;
    }
    phase = Phase.READY;
    activeLookupGeneration = -1;
    if (isCurrentCustomerSession(generation)) {
      status.accept("Monthly promotion could not be loaded. It will be checked again later.");
    }
  }

  private void presentPending() {
    PromotionService.PendingPromotion pending = pendingPresentation;
    if (pending == null || !view.canShow()) {
      return;
    }
    if (!promotions.canPresent(pending)) {
      pendingPresentation = null;
      phase = Phase.READY;
      if (isCurrentCustomerSession(pending.sessionGeneration())) {
        checkPending = true;
      }
      advance();
      return;
    }
    phase = Phase.DISPLAYING_UNSEEN;
    activeViewPresentation = pending;
    try {
      view.show(pending, () -> onVisible(pending), () -> onDismissed(pending));
    } catch (RuntimeException failure) {
      phase = Phase.READY;
      activeViewPresentation = null;
      pendingPresentation = null;
      status.accept("Monthly promotion could not be displayed. It will be checked again later.");
    }
  }

  private void onVisible(PromotionService.PendingPromotion pending) {
    requireEdt();
    if (phase != Phase.DISPLAYING_UNSEEN || activeViewPresentation != pending) {
      return;
    }
    var delivery = promotions.markPresented(pending);
    if (delivery.isEmpty()) {
      pendingPresentation = null;
      phase = Phase.READY;
      activeViewPresentation = null;
      view.close();
      if (isCurrentCustomerSession(pending.sessionGeneration())) {
        checkPending = true;
      }
      advance();
      return;
    }
    phase = Phase.DISPLAYING_SEEN;
    pendingPresentation = null;
    try {
      deliveries.enqueue(delivery.orElseThrow());
    } catch (IllegalStateException rejected) {
      status.accept("Monthly promotion was shown but its display receipt could not be queued.");
    }
  }

  private void onDismissed(PromotionService.PendingPromotion pending) {
    requireEdt();
    if (!isDisplaying() || activeViewPresentation != pending) {
      return;
    }
    activeViewPresentation = null;
    if (phase == Phase.DISPLAYING_UNSEEN) {
      phase = Phase.DEFERRED;
      return;
    }
    phase = Phase.READY;
    if (pendingPresentation == pending) {
      pendingPresentation = null;
    }
    if (!currentMonth().equals(pending.month())) {
      checkPending = true;
    }
    advance();
  }

  private void onTaskState(AccessTasks.State state) {
    requireEdt();
    taskState = state;
    if (!state.busy()) {
      SwingUtilities.invokeLater(
          () -> {
            if (!taskState.busy()) {
              advance();
            }
          });
    }
  }

  private void onReceiptState(PromotionDeliveryQueue.ReceiptState state) {
    requireEdt();
    boolean newFailure = state.failed() > 0 && failedReceiptCount == 0;
    failedReceiptCount = state.failed();
    receiptState = state;
    if (newFailure) {
      status.accept("A promotion was shown, but its display status could not be saved yet.");
    }
    if (state.waiting() == 0 && state.inFlight() == 0) {
      advance();
    }
  }

  private boolean receiptBusy() {
    return receiptState.waiting() > 0 || receiptState.inFlight() > 0;
  }

  private boolean isDisplaying() {
    return phase == Phase.DISPLAYING_UNSEEN || phase == Phase.DISPLAYING_SEEN;
  }

  private boolean isCurrentCustomerSession(long generation) {
    return session
        .principal()
        .filter(principal -> principal.role() == UserRole.CUSTOMER)
        .filter(principal -> session.isCurrent(generation, principal))
        .isPresent();
  }

  private YearMonth currentMonth() {
    return YearMonth.from(clock.instant().atZone(clock.getZone()));
  }

  private static void requireEdt() {
    if (!SwingUtilities.isEventDispatchThread()) {
      throw new IllegalStateException("Promotion notification coordination must run on the EDT");
    }
  }

  public interface View {
    boolean canShow();

    void show(PromotionService.PendingPromotion pending, Runnable onVisible, Runnable onDismissed);

    void close();
  }

  /**
   * Each value captures one valid lifecycle state. LOOKUP_RUNNING owns one generation token;
   * PRESENTATION_PENDING owns an unshown promotion; display states own the active view, with the
   * receipt-issued boundary encoded by DISPLAYING_SEEN. DEFERRED retries only after focus returns.
   */
  private enum Phase {
    SUSPENDED,
    READY,
    LOOKUP_RUNNING,
    PRESENTATION_PENDING,
    DISPLAYING_UNSEEN,
    DISPLAYING_SEEN,
    DEFERRED
  }
}
