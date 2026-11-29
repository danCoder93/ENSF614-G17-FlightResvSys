package presentation.access;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;

/** Drains application-owned work before allowing the persistence factory to close. */
public final class ApplicationShutdownCoordinator {
  private final AccessTasks tasks;
  private final PromotionDeliveryQueue deliveries;
  private final ExecutorService ioWorker;
  private final BooleanSupplier isIoWorkerThread;
  private final Runnable closePersistence;

  public ApplicationShutdownCoordinator(
      AccessTasks tasks,
      PromotionDeliveryQueue deliveries,
      ExecutorService ioWorker,
      BooleanSupplier isIoWorkerThread,
      Runnable closePersistence) {
    this.tasks = Objects.requireNonNull(tasks, "tasks");
    this.deliveries = Objects.requireNonNull(deliveries, "deliveries");
    this.ioWorker = Objects.requireNonNull(ioWorker, "ioWorker");
    this.isIoWorkerThread = Objects.requireNonNull(isIoWorkerThread, "isIoWorkerThread");
    this.closePersistence = Objects.requireNonNull(closePersistence, "closePersistence");
  }

  /**
   * Waits for accepted operations and receipts within the deadline, then continues safely off the
   * EDT until the shared worker has stopped before closing persistence.
   */
  public ShutdownResult shutdown(Duration timeout, Consumer<String> progress) {
    Objects.requireNonNull(progress, "progress");
    if (SwingUtilities.isEventDispatchThread() || isIoWorkerThread.getAsBoolean()) {
      throw new IllegalStateException("Application shutdown must not block the EDT or I/O worker");
    }
    long deadline = deadlineAfter(timeout);
    tasks.stopAccepting();

    boolean accessIdleBeforeDeadline = tasks.awaitIdle(remaining(deadline));
    if (!accessIdleBeforeDeadline) {
      progress.accept("Shutdown is waiting for an active application operation to finish.");
    }

    PromotionDeliveryQueue.FlushResult receiptResult = null;
    RuntimeException receiptFailure = null;
    try {
      receiptResult = deliveries.drainAndClose(remaining(deadline));
    } catch (RuntimeException failure) {
      receiptFailure = failure;
      progress.accept("Some promotion display receipts could not be drained.");
    }

    ioWorker.shutdown();
    boolean interrupted = false;
    boolean workerTerminatedBeforeDeadline = false;
    try {
      workerTerminatedBeforeDeadline =
          ioWorker.awaitTermination(remaining(deadline).toNanos(), TimeUnit.NANOSECONDS);
    } catch (InterruptedException exception) {
      interrupted = true;
    }
    if (!workerTerminatedBeforeDeadline) {
      progress.accept("Shutdown is waiting for an active database operation to finish.");
      interrupted |= awaitTerminationUninterruptibly();
    }

    tasks.close();
    closePersistence.run();
    if (interrupted) {
      Thread.currentThread().interrupt();
    }
    return new ShutdownResult(
        accessIdleBeforeDeadline,
        receiptResult,
        workerTerminatedBeforeDeadline || ioWorker.isTerminated(),
        receiptFailure);
  }

  private static long deadlineAfter(Duration timeout) {
    Objects.requireNonNull(timeout, "timeout");
    if (timeout.isNegative()) {
      throw new IllegalArgumentException("timeout must not be negative");
    }
    long timeoutNanos;
    try {
      timeoutNanos = timeout.toNanos();
    } catch (ArithmeticException overflow) {
      timeoutNanos = Long.MAX_VALUE;
    }
    long now = System.nanoTime();
    if (timeoutNanos == Long.MAX_VALUE || now > Long.MAX_VALUE - timeoutNanos) {
      return Long.MAX_VALUE;
    }
    return now + timeoutNanos;
  }

  private static Duration remaining(long deadline) {
    if (deadline == Long.MAX_VALUE) {
      return Duration.ofNanos(Long.MAX_VALUE);
    }
    return Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
  }

  private boolean awaitTerminationUninterruptibly() {
    boolean interrupted = false;
    while (!ioWorker.isTerminated()) {
      try {
        ioWorker.awaitTermination(1, TimeUnit.DAYS);
      } catch (InterruptedException exception) {
        interrupted = true;
      }
    }
    return interrupted;
  }

  public record ShutdownResult(
      boolean accessIdleBeforeDeadline,
      PromotionDeliveryQueue.FlushResult receiptDrain,
      boolean workerTerminated,
      RuntimeException receiptFailure) {}
}
