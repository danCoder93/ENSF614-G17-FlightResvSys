package presentation.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;

class AccessTasksTest {
  @Test
  void obsoleteReadResultIsDiscardedAndCleanupRunsOnce() throws Exception {
    var session = new SessionManager();
    long generation = session.beginLoginAttempt();
    var tasks = new AccessTasks(session);
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var workCalls = new AtomicInteger();
    var cleanupCalls = new AtomicInteger();
    var callbackCalls = new AtomicInteger();

    assertTrue(
        tasks.submit(
            generation,
            false,
            () -> {
              workCalls.incrementAndGet();
              started.countDown();
              release.await(5, TimeUnit.SECONDS);
              return "private profile result";
            },
            ignored -> callbackCalls.incrementAndGet(),
            ignored -> callbackCalls.incrementAndGet(),
            cleanupCalls::incrementAndGet));
    assertTrue(started.await(5, TimeUnit.SECONDS));
    session.clear();
    release.countDown();
    tasks.awaitIdle();

    assertEquals(1, workCalls.get());
    assertEquals(1, cleanupCalls.get());
    assertEquals(0, callbackCalls.get());
    tasks.close();
  }

  @Test
  void rejectsOverlappingWorkAndCleansUpTheRejectedSnapshot() throws Exception {
    var session = new SessionManager();
    long generation = session.beginLoginAttempt();
    var tasks = new AccessTasks(session);
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var rejectedWorkCalls = new AtomicInteger();
    var rejectedCleanupCalls = new AtomicInteger();

    assertTrue(
        tasks.submit(
            generation,
            true,
            () -> {
              started.countDown();
              release.await(5, TimeUnit.SECONDS);
              return null;
            },
            ignored -> {},
            ignored -> {},
            () -> {}));
    assertTrue(started.await(5, TimeUnit.SECONDS));
    assertTrue(tasks.mutationRunning());
    assertFalse(
        tasks.submit(
            generation,
            false,
            () -> {
              rejectedWorkCalls.incrementAndGet();
              return null;
            },
            ignored -> {},
            ignored -> {},
            rejectedCleanupCalls::incrementAndGet));
    assertEquals(1, rejectedCleanupCalls.get());
    release.countDown();
    tasks.awaitIdle();
    assertFalse(tasks.mutationRunning());
    assertEquals(0, rejectedWorkCalls.get());
    tasks.close();
  }

  @Test
  void successfulCallbackRunsOnEdtAfterSecretCleanupAndStateReturnsIdle() throws Exception {
    var session = new SessionManager();
    long generation = session.beginLoginAttempt();
    var tasks = new AccessTasks(session);
    var cleaned = new AtomicReference<>(false);
    var callbackOnEdt = new AtomicReference<>(false);
    var result = new AtomicReference<String>();

    assertTrue(
        tasks.submit(
            generation,
            false,
            () -> "done",
            value -> {
              callbackOnEdt.set(SwingUtilities.isEventDispatchThread());
              assertTrue(cleaned.get());
              result.set(value);
            },
            failure -> {
              throw new AssertionError(failure);
            },
            () -> cleaned.set(true)));
    tasks.awaitIdle();

    assertTrue(callbackOnEdt.get());
    assertEquals("done", result.get());
    assertFalse(tasks.mutationRunning());
    tasks.close();
  }

  @Test
  void successfulCallbackFailureIsReportedAndDoesNotLeaveTheWorkerBusy() throws Exception {
    var session = new SessionManager();
    long generation = session.beginLoginAttempt();
    var tasks = new AccessTasks(session);
    var cleanupCalls = new AtomicInteger();
    var callbackFailure = new AtomicReference<Throwable>();

    assertTrue(
        tasks.submit(
            generation,
            false,
            () -> "authenticated principal",
            ignored -> {
              throw new IllegalStateException("navigation failed");
            },
            callbackFailure::set,
            cleanupCalls::incrementAndGet));
    tasks.awaitIdle();

    assertTrue(callbackFailure.get() instanceof IllegalStateException);
    assertEquals(1, cleanupCalls.get());
    assertFalse(tasks.isBusy());
    tasks.close();
  }

  @Test
  void jvmErrorsAreNotSwallowedAndStillReleaseTheWorkerLifecycle() throws Exception {
    var session = new SessionManager();
    long generation = session.beginLoginAttempt();
    var uncaught = new AtomicReference<Throwable>();
    var uncaughtSignal = new CountDownLatch(1);
    var worker =
        java.util.concurrent.Executors.newSingleThreadExecutor(
            runnable -> {
              Thread thread = new Thread(runnable);
              thread.setUncaughtExceptionHandler(
                  (ignored, failure) -> {
                    uncaught.set(failure);
                    uncaughtSignal.countDown();
                  });
              return thread;
            });
    var tasks = new AccessTasks(session, worker);
    var cleanupCalls = new AtomicInteger();
    var callbackCalls = new AtomicInteger();

    assertTrue(
        tasks.submit(
            generation,
            false,
            () -> {
              throw new AssertionError("fatal worker error");
            },
            ignored -> callbackCalls.incrementAndGet(),
            ignored -> callbackCalls.incrementAndGet(),
            cleanupCalls::incrementAndGet));
    tasks.awaitIdle();

    assertTrue(uncaughtSignal.await(5, TimeUnit.SECONDS));
    assertTrue(uncaught.get() instanceof AssertionError);
    assertEquals(1, cleanupCalls.get());
    assertEquals(0, callbackCalls.get());
    tasks.close();
  }

  @Test
  void staleGenerationIsRejectedAndAwaitIdleCannotBlockTheEdt() throws Exception {
    var session = new SessionManager();
    long staleGeneration = session.beginLoginAttempt();
    var tasks = new AccessTasks(session);
    session.clear();
    var workCalls = new AtomicInteger();
    var cleanupCalls = new AtomicInteger();

    assertFalse(
        tasks.submit(
            staleGeneration,
            false,
            () -> {
              workCalls.incrementAndGet();
              return null;
            },
            ignored -> {},
            ignored -> {},
            cleanupCalls::incrementAndGet));
    assertEquals(0, workCalls.get());
    assertEquals(1, cleanupCalls.get());
    var edtFailure = new AtomicReference<Throwable>();
    SwingUtilities.invokeAndWait(
        () -> {
          try {
            tasks.awaitIdle();
          } catch (Throwable failure) {
            edtFailure.set(failure);
          }
        });
    assertTrue(edtFailure.get() instanceof IllegalStateException);
    tasks.stopAccepting();
    assertFalse(
        tasks.submit(
            session.generation(), false, () -> null, ignored -> {}, ignored -> {}, () -> {}));
    tasks.close();
  }

  @Test
  void closingTasksWithABorrowedWorkerDoesNotShutDownTheApplicationExecutor() throws Exception {
    var session = new SessionManager();
    var worker = java.util.concurrent.Executors.newSingleThreadExecutor();
    var tasks = new AccessTasks(session, worker, false);

    tasks.close();

    assertFalse(worker.isShutdown());
    assertEquals(
        "still available", worker.submit(() -> "still available").get(5, TimeUnit.SECONDS));
    worker.shutdown();
    assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
  }

  @Test
  void deadlineAwareIdleWaitReturnsFalseWhileWorkIsRunningThenTrueAfterItSettles()
      throws Exception {
    var session = new SessionManager();
    long generation = session.beginLoginAttempt();
    var tasks = new AccessTasks(session);
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    assertTrue(
        tasks.submit(
            generation,
            false,
            () -> {
              started.countDown();
              release.await(5, TimeUnit.SECONDS);
              return null;
            },
            ignored -> {},
            failure -> {},
            () -> {}));
    assertTrue(started.await(5, TimeUnit.SECONDS));

    assertFalse(tasks.awaitIdle(Duration.ZERO));
    release.countDown();
    assertTrue(tasks.awaitIdle(Duration.ofSeconds(5)));
    tasks.close();
  }
}
