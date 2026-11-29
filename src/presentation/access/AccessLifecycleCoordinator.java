package presentation.access;

import java.time.Duration;
import java.util.Objects;
import java.util.function.Consumer;

/** Runs bounded session drains and safe application shutdown away from Swing event handlers. */
final class AccessLifecycleCoordinator {
  private final AccessTasks tasks;
  private final PromotionDeliveryQueue deliveries;
  private final ApplicationShutdownCoordinator shutdown;

  AccessLifecycleCoordinator(
      AccessTasks tasks,
      PromotionDeliveryQueue deliveries,
      ApplicationShutdownCoordinator shutdown) {
    this.tasks = Objects.requireNonNull(tasks, "tasks");
    this.deliveries = Objects.requireNonNull(deliveries, "deliveries");
    this.shutdown = Objects.requireNonNull(shutdown, "shutdown");
  }

  LogoutResult drainForLogout(Duration timeout) {
    long deadline = deadlineAfter(timeout);
    boolean accessIdle = tasks.awaitIdle(remaining(deadline));
    PromotionDeliveryQueue.FlushResult receiptDrain = null;
    RuntimeException receiptFailure = null;
    try {
      receiptDrain = deliveries.flush(remaining(deadline));
    } catch (RuntimeException failure) {
      receiptFailure = failure;
    }
    return new LogoutResult(accessIdle, receiptDrain, receiptFailure);
  }

  ApplicationShutdownCoordinator.ShutdownResult shutdown(
      Duration timeout, Consumer<String> progress) {
    return shutdown.shutdown(timeout, progress);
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
    return timeoutNanos == Long.MAX_VALUE || now > Long.MAX_VALUE - timeoutNanos
        ? Long.MAX_VALUE
        : now + timeoutNanos;
  }

  private static Duration remaining(long deadline) {
    return Duration.ofNanos(
        deadline == Long.MAX_VALUE ? Long.MAX_VALUE : Math.max(0, deadline - System.nanoTime()));
  }

  record LogoutResult(
      boolean accessIdle,
      PromotionDeliveryQueue.FlushResult receiptDrain,
      RuntimeException receiptFailure) {}
}
