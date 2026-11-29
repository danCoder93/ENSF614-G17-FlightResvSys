package presentation.access;

import business.interfaces.access.CurrentSession;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.SwingUtilities;

/** Runs one background operation and gates its completion by the session generation. */
public final class AccessTasks implements AutoCloseable {
  private static final Logger LOGGER = Logger.getLogger(AccessTasks.class.getName());
  private final CurrentSession session;
  private final ExecutorService worker;
  private final boolean ownsWorker;
  private final Object stateLock = new Object();
  private final List<Consumer<State>> stateListeners = new ArrayList<>();
  private boolean accepting = true;
  private boolean active;
  private boolean mutation;

  public AccessTasks(CurrentSession session) {
    this(
        session,
        Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("package-a-access-worker").factory()),
        true);
  }

  AccessTasks(CurrentSession session, ExecutorService worker) {
    this(session, worker, true);
  }

  public AccessTasks(CurrentSession session, ExecutorService worker, boolean ownsWorker) {
    this.session = Objects.requireNonNull(session, "session");
    this.worker = Objects.requireNonNull(worker, "worker");
    this.ownsWorker = ownsWorker;
  }

  public <T> boolean submit(
      long expectedGeneration,
      boolean isMutation,
      Callable<T> work,
      Consumer<T> onSuccess,
      Consumer<Throwable> onFailure,
      Runnable cleanup) {
    Objects.requireNonNull(work, "work");
    Objects.requireNonNull(onSuccess, "onSuccess");
    Objects.requireNonNull(onFailure, "onFailure");
    Objects.requireNonNull(cleanup, "cleanup");

    boolean accepted;
    synchronized (stateLock) {
      accepted = accepting && !active && session.generation() == expectedGeneration;
      if (accepted) {
        active = true;
        mutation = isMutation;
      }
    }
    if (!accepted) {
      cleanupSafely(cleanup);
      return false;
    }
    notifyStateListeners();

    try {
      worker.execute(() -> execute(expectedGeneration, work, onSuccess, onFailure, cleanup));
      return true;
    } catch (RejectedExecutionException exception) {
      try {
        cleanupSafely(cleanup);
      } finally {
        finishOperation();
      }
      SwingUtilities.invokeLater(
          () -> {
            if (session.generation() == expectedGeneration) {
              notifyFailure(onFailure, exception);
            }
          });
      return false;
    }
  }

  public boolean mutationRunning() {
    synchronized (stateLock) {
      return active && mutation;
    }
  }

  public boolean isBusy() {
    synchronized (stateLock) {
      return active;
    }
  }

  public void addStateListener(Consumer<State> listener) {
    Objects.requireNonNull(listener, "listener");
    State current;
    synchronized (stateLock) {
      stateListeners.add(listener);
      current = new State(active, active && mutation);
    }
    runOnEdt(() -> listener.accept(current));
  }

  public void stopAccepting() {
    synchronized (stateLock) {
      accepting = false;
    }
  }

  public void awaitIdle() {
    if (SwingUtilities.isEventDispatchThread()) {
      throw new IllegalStateException("Cannot wait for access work on the event-dispatch thread.");
    }
    synchronized (stateLock) {
      while (active) {
        try {
          stateLock.wait();
        } catch (InterruptedException exception) {
          Thread.currentThread().interrupt();
          throw new IllegalStateException("Interrupted while waiting for access work.", exception);
        }
      }
    }
  }

  /** Waits for the accepted operation to settle until the supplied deadline. */
  public boolean awaitIdle(Duration timeout) {
    Objects.requireNonNull(timeout, "timeout");
    if (SwingUtilities.isEventDispatchThread()) {
      throw new IllegalStateException("Cannot wait for access work on the event-dispatch thread.");
    }
    if (timeout.isNegative()) {
      throw new IllegalArgumentException("timeout must not be negative");
    }
    long timeoutNanos;
    try {
      timeoutNanos = timeout.toNanos();
    } catch (ArithmeticException overflow) {
      timeoutNanos = Long.MAX_VALUE;
    }
    long startedAt = System.nanoTime();
    synchronized (stateLock) {
      while (active) {
        long remaining = timeoutNanos - (System.nanoTime() - startedAt);
        if (remaining <= 0) {
          return false;
        }
        try {
          long millis = remaining / 1_000_000;
          int nanos = (int) (remaining % 1_000_000);
          stateLock.wait(millis, nanos);
        } catch (InterruptedException exception) {
          Thread.currentThread().interrupt();
          return false;
        }
      }
      return true;
    }
  }

  @Override
  public void close() {
    stopAccepting();
    awaitIdle();
    if (ownsWorker) {
      worker.shutdown();
    }
  }

  private <T> void execute(
      long expectedGeneration,
      Callable<T> work,
      Consumer<T> onSuccess,
      Consumer<Throwable> onFailure,
      Runnable cleanup) {
    T result = null;
    Exception failure = null;
    Error fatal = null;
    boolean shouldRun = session.generation() == expectedGeneration;
    if (shouldRun) {
      try {
        result = work.call();
      } catch (Exception exception) {
        failure = exception;
      } catch (Error error) {
        fatal = error;
      }
    }
    RuntimeException cleanupFailure = null;
    try {
      cleanupFailure = cleanupSafely(cleanup);
    } catch (Error error) {
      fatal = error;
    }
    if (fatal != null) {
      logCallbackFailure(fatal);
      SwingUtilities.invokeLater(this::finishOperation);
      throw fatal;
    }
    if (failure == null && cleanupFailure != null) {
      failure = cleanupFailure;
    }

    T completedResult = result;
    Exception completedFailure = failure;
    SwingUtilities.invokeLater(
        () -> {
          try {
            if (session.generation() == expectedGeneration) {
              if (completedFailure == null) {
                try {
                  onSuccess.accept(completedResult);
                } catch (RuntimeException callbackFailure) {
                  logCallbackFailure(callbackFailure);
                  notifyFailure(onFailure, callbackFailure);
                }
              } else {
                notifyFailure(onFailure, completedFailure);
              }
            }
          } finally {
            finishOperation();
          }
        });
  }

  private RuntimeException cleanupSafely(Runnable cleanup) {
    try {
      cleanup.run();
      return null;
    } catch (RuntimeException failure) {
      return failure;
    }
  }

  private static void notifyFailure(Consumer<Throwable> onFailure, Throwable failure) {
    try {
      onFailure.accept(failure);
    } catch (RuntimeException callbackFailure) {
      logCallbackFailure(callbackFailure);
    }
  }

  private static void logCallbackFailure(Throwable failure) {
    LOGGER.log(
        Level.WARNING, "Access task callback failed: {0}", failure.getClass().getSimpleName());
  }

  private void finishOperation() {
    List<Consumer<State>> listeners;
    State completed;
    synchronized (stateLock) {
      active = false;
      mutation = false;
      listeners = List.copyOf(stateListeners);
      completed = new State(false, false);
      stateLock.notifyAll();
    }
    for (Consumer<State> listener : listeners) {
      runOnEdt(() -> listener.accept(completed));
    }
  }

  private void notifyStateListeners() {
    List<Consumer<State>> listeners;
    State current;
    synchronized (stateLock) {
      listeners = List.copyOf(stateListeners);
      current = new State(active, active && mutation);
    }
    for (Consumer<State> listener : listeners) {
      runOnEdt(() -> listener.accept(current));
    }
  }

  private static void runOnEdt(Runnable action) {
    if (SwingUtilities.isEventDispatchThread()) {
      action.run();
    } else {
      SwingUtilities.invokeLater(action);
    }
  }

  public record State(boolean busy, boolean mutationRunning) {}
}
