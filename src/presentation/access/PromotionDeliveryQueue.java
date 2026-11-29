package presentation.access;

import business.application.promotion.PromotionService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.SwingUtilities;

/** Persists issued promotion deliveries independently of login-session lifetime. */
public final class PromotionDeliveryQueue {
  private static final Logger LOGGER = Logger.getLogger(PromotionDeliveryQueue.class.getName());
  private final ExecutorService ioWorker;
  private final BooleanSupplier isIoWorkerThread;
  private final Consumer<PromotionService.Delivery> persist;
  private final Object lock = new Object();
  private final Map<DeliveryKey, Entry> outstanding = new HashMap<>();
  private final Set<DeliveryKey> completed = new HashSet<>();
  private final List<Consumer<ReceiptState>> listeners = new ArrayList<>();
  private boolean accepting = true;
  private int savedCount;

  public PromotionDeliveryQueue(
      ExecutorService ioWorker,
      BooleanSupplier isIoWorkerThread,
      Consumer<PromotionService.Delivery> persist) {
    this.ioWorker = Objects.requireNonNull(ioWorker, "ioWorker");
    this.isIoWorkerThread = Objects.requireNonNull(isIoWorkerThread, "isIoWorkerThread");
    this.persist = Objects.requireNonNull(persist, "persist");
  }

  /** Enqueues an issued event; duplicate customer/month events retain the first event. */
  public void enqueue(PromotionService.Delivery delivery) {
    Objects.requireNonNull(delivery, "delivery");
    Entry entry;
    synchronized (lock) {
      if (!accepting) {
        throw new IllegalStateException("Promotion receipt queue is no longer accepting events");
      }
      DeliveryKey key = new DeliveryKey(delivery.customerId(), delivery.month());
      if (completed.contains(key) || outstanding.containsKey(key)) {
        return;
      }
      entry = new Entry(key, delivery);
      entry.status = Status.QUEUED;
      outstanding.put(key, entry);
    }
    publishState();
    submit(entry);
  }

  /** Retries each currently failed receipt once. */
  public void retryPending() {
    List<Entry> retries = new ArrayList<>();
    synchronized (lock) {
      for (Entry entry : outstanding.values()) {
        if (entry.status == Status.FAILED) {
          entry.status = Status.QUEUED;
          retries.add(entry);
        }
      }
    }
    if (!retries.isEmpty()) {
      publishState();
      retries.forEach(this::submit);
    }
  }

  public ReceiptState state() {
    synchronized (lock) {
      return stateLocked();
    }
  }

  public void addStateListener(Consumer<ReceiptState> listener) {
    Objects.requireNonNull(listener, "listener");
    ReceiptState current;
    synchronized (lock) {
      listeners.add(listener);
      current = stateLocked();
    }
    runOnEdt(() -> listener.accept(current));
  }

  /**
   * Retries failures and waits for this call's receipt set to settle; never call on EDT or
   * ioWorker.
   */
  public FlushResult flush(Duration timeout) {
    requireBlockingCaller();
    long timeoutNanos = timeoutNanos(timeout);
    Set<DeliveryKey> targets;
    synchronized (lock) {
      targets = Set.copyOf(outstanding.keySet());
    }
    retryPending();
    return awaitTargets(targets, timeoutNanos);
  }

  /** Stops accepting events, retries outstanding receipts, and performs a bounded non-EDT drain. */
  public FlushResult drainAndClose(Duration timeout) {
    requireBlockingCaller();
    synchronized (lock) {
      accepting = false;
    }
    publishState();
    return flush(timeout);
  }

  private void submit(Entry entry) {
    try {
      ioWorker.execute(() -> persist(entry));
    } catch (RejectedExecutionException exception) {
      fail(entry, exception);
    }
  }

  private void persist(Entry entry) {
    synchronized (lock) {
      if (outstanding.get(entry.key) != entry || entry.status != Status.QUEUED) {
        return;
      }
      entry.status = Status.IN_FLIGHT;
    }
    publishState();

    RuntimeException failure = null;
    try {
      persist.accept(entry.delivery);
    } catch (RuntimeException exception) {
      failure = exception;
      LOGGER.log(
          Level.WARNING,
          "Promotion display receipt persistence failed: {0}",
          exception.getClass().getSimpleName());
    }

    synchronized (lock) {
      if (outstanding.get(entry.key) != entry) {
        return;
      }
      if (failure == null) {
        outstanding.remove(entry.key);
        completed.add(entry.key);
        savedCount++;
      } else {
        entry.status = Status.FAILED;
      }
      lock.notifyAll();
    }
    publishState();
  }

  private void fail(Entry entry, RuntimeException failure) {
    synchronized (lock) {
      if (outstanding.get(entry.key) == entry) {
        entry.status = Status.FAILED;
        lock.notifyAll();
      }
    }
    LOGGER.log(
        Level.WARNING,
        "Promotion display receipt submission failed: {0}",
        failure.getClass().getSimpleName());
    publishState();
  }

  private FlushResult awaitTargets(Set<DeliveryKey> targets, long timeoutNanos) {
    long startedAt = System.nanoTime();
    boolean timedOut = false;
    synchronized (lock) {
      while (hasUnsettledTarget(targets)) {
        long remaining = timeoutNanos - (System.nanoTime() - startedAt);
        if (remaining <= 0) {
          timedOut = true;
          break;
        }
        try {
          TimeUnit.NANOSECONDS.timedWait(lock, remaining);
        } catch (InterruptedException exception) {
          Thread.currentThread().interrupt();
          timedOut = true;
          break;
        }
      }
      int failed = 0;
      int inFlight = 0;
      int waiting = 0;
      for (DeliveryKey key : targets) {
        Entry entry = outstanding.get(key);
        if (entry == null) {
          continue;
        }
        switch (entry.status) {
          case FAILED -> failed++;
          case QUEUED -> waiting++;
          case IN_FLIGHT -> inFlight++;
        }
      }
      return new FlushResult(savedCount, failed, waiting + inFlight, timedOut);
    }
  }

  private boolean hasUnsettledTarget(Set<DeliveryKey> targets) {
    for (DeliveryKey key : targets) {
      Entry entry = outstanding.get(key);
      if (entry != null && entry.status != Status.FAILED) {
        return true;
      }
    }
    return false;
  }

  private ReceiptState stateLocked() {
    int waiting = 0;
    int inFlight = 0;
    int failed = 0;
    for (Entry entry : outstanding.values()) {
      switch (entry.status) {
        case QUEUED -> waiting++;
        case IN_FLIGHT -> inFlight++;
        case FAILED -> failed++;
      }
    }
    return new ReceiptState(waiting, inFlight, failed, accepting);
  }

  private void publishState() {
    List<Consumer<ReceiptState>> snapshot;
    ReceiptState current;
    synchronized (lock) {
      snapshot = List.copyOf(listeners);
      current = stateLocked();
    }
    for (Consumer<ReceiptState> listener : snapshot) {
      runOnEdt(() -> listener.accept(current));
    }
  }

  private void requireBlockingCaller() {
    if (SwingUtilities.isEventDispatchThread() || isIoWorkerThread.getAsBoolean()) {
      throw new IllegalStateException(
          "Promotion receipt drains must not block the EDT or I/O worker");
    }
  }

  private static long timeoutNanos(Duration timeout) {
    Objects.requireNonNull(timeout, "timeout");
    if (timeout.isNegative()) {
      throw new IllegalArgumentException("timeout must not be negative");
    }
    try {
      return timeout.toNanos();
    } catch (ArithmeticException overflow) {
      return Long.MAX_VALUE;
    }
  }

  private static void runOnEdt(Runnable action) {
    if (SwingUtilities.isEventDispatchThread()) {
      action.run();
    } else {
      SwingUtilities.invokeLater(action);
    }
  }

  public record ReceiptState(int waiting, int inFlight, int failed, boolean accepting) {}

  /** `saved` is cumulative for the lifetime of this queue; failures/outstanding are current. */
  public record FlushResult(int saved, int failed, int outstanding, boolean timedOut) {}

  private enum Status {
    QUEUED,
    IN_FLIGHT,
    FAILED
  }

  private record DeliveryKey(long customerId, java.time.YearMonth month) {}

  private static final class Entry {
    private final DeliveryKey key;
    private final PromotionService.Delivery delivery;
    private Status status;

    private Entry(DeliveryKey key, PromotionService.Delivery delivery) {
      this.key = key;
      this.delivery = delivery;
    }
  }
}
