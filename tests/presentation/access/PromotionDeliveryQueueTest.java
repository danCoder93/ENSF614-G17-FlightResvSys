package presentation.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.application.promotion.PromotionService;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.promotion.PromotionRepositoryScope;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.jpa.promotion.JpaPromotionRepositoryScope;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PromotionDeliveryQueueTest {
  @Test
  void duplicateEnqueuePersistsOneDeliveryAndBorrowedWorkerRemainsOpen(@TempDir Path dir)
      throws Exception {
    var dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("queue-coalesce.db")));
    DatabaseMigrator.migrate(dataSource);
    PromotionService.Delivery delivery = issuedDelivery(dataSource, 1);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService worker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "promotion-queue-test-worker");
              workerThread.set(thread);
              return thread;
            });
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var writes = new AtomicInteger();
    var saved = new AtomicReference<PromotionService.Delivery>();
    var queue =
        new PromotionDeliveryQueue(
            worker,
            () -> Thread.currentThread() == workerThread.get(),
            event -> {
              writes.incrementAndGet();
              saved.set(event);
              entered.countDown();
              awaitRelease(release);
            });
    try {
      queue.enqueue(delivery);
      queue.enqueue(delivery);
      assertTrue(entered.await(5, TimeUnit.SECONDS));
      assertEquals(1, queue.state().inFlight());
      release.countDown();
      var result = queue.flush(java.time.Duration.ofSeconds(5));
      assertEquals(1, writes.get());
      assertEquals(delivery, saved.get());
      assertEquals(0, result.failed());
      assertEquals(0, result.outstanding());
      queue.drainAndClose(java.time.Duration.ofSeconds(5));
      assertFalse(worker.isShutdown());
    } finally {
      release.countDown();
      worker.shutdown();
      assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
    }
  }

  @Test
  void failedReceiptCanBeRetriedOnceAndShutdownTimeoutDoesNotPretendItWasSaved(@TempDir Path dir)
      throws Exception {
    var dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("queue-retry.db")));
    DatabaseMigrator.migrate(dataSource);
    PromotionService.Delivery delivery = issuedDelivery(dataSource, 1);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService worker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "promotion-queue-retry-worker");
              workerThread.set(thread);
              return thread;
            });
    var attempts = new AtomicInteger();
    var firstAttempt = new CountDownLatch(1);
    var failurePublished = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var secondAttempt = new CountDownLatch(1);
    var queue =
        new PromotionDeliveryQueue(
            worker,
            () -> Thread.currentThread() == workerThread.get(),
            ignored -> {
              int attempt = attempts.incrementAndGet();
              if (attempt == 1) {
                firstAttempt.countDown();
                throw new IllegalStateException("transient storage failure");
              }
              secondAttempt.countDown();
              awaitRelease(release);
            });
    queue.addStateListener(
        state -> {
          if (state.failed() == 1) {
            failurePublished.countDown();
          }
        });
    try {
      queue.enqueue(delivery);
      assertTrue(firstAttempt.await(5, TimeUnit.SECONDS));
      assertTrue(failurePublished.await(5, TimeUnit.SECONDS));
      assertEquals(1, queue.state().failed());
      queue.retryPending();
      assertTrue(secondAttempt.await(5, TimeUnit.SECONDS));
      var timeout = queue.drainAndClose(java.time.Duration.ZERO);
      assertTrue(timeout.timedOut());
      assertEquals(1, timeout.outstanding());
      release.countDown();
      assertEquals(2, attempts.get());
      var drained = queue.drainAndClose(java.time.Duration.ofSeconds(5));
      assertFalse(drained.timedOut());
      assertEquals(0, drained.outstanding());
      assertEquals(1, drained.saved());
      assertFalse(worker.isShutdown());
    } finally {
      release.countDown();
      worker.shutdown();
      assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
    }
  }

  @Test
  void blockingDrainIsRejectedOnTheSwingEdtAndSharedIoWorker(@TempDir Path dir) throws Exception {
    var dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("queue-guard.db")));
    DatabaseMigrator.migrate(dataSource);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService worker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "promotion-queue-guard-worker");
              workerThread.set(thread);
              return thread;
            });
    var queue =
        new PromotionDeliveryQueue(
            worker, () -> Thread.currentThread() == workerThread.get(), ignored -> {});
    try {
      var workerFailure = new AtomicReference<Throwable>();
      var workerDone = new CountDownLatch(1);
      worker.execute(
          () -> {
            try {
              queue.flush(java.time.Duration.ZERO);
            } catch (Throwable failure) {
              workerFailure.set(failure);
            } finally {
              workerDone.countDown();
            }
          });
      assertTrue(workerDone.await(5, TimeUnit.SECONDS));
      assertTrue(workerFailure.get() instanceof IllegalStateException);

      var edtFailure = new AtomicReference<Throwable>();
      SwingUtilities.invokeAndWait(
          () -> {
            try {
              queue.flush(java.time.Duration.ZERO);
            } catch (Throwable failure) {
              edtFailure.set(failure);
            }
          });
      assertTrue(edtFailure.get() instanceof IllegalStateException);
    } finally {
      worker.shutdown();
      assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS));
    }
  }

  @Test
  void rejectedWorkerSubmissionRetainsAndReportsTheDelivery(@TempDir Path dir) throws Exception {
    var dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("queue-rejected.db")));
    DatabaseMigrator.migrate(dataSource);
    PromotionService.Delivery delivery = issuedDelivery(dataSource, 1);
    ExecutorService worker = Executors.newSingleThreadExecutor();
    worker.shutdown();
    var queue = new PromotionDeliveryQueue(worker, () -> false, ignored -> {});

    queue.enqueue(delivery);

    assertEquals(1, queue.state().failed());
    var result = queue.drainAndClose(java.time.Duration.ZERO);
    assertEquals(1, result.failed());
    assertEquals(0, result.outstanding());
    assertFalse(result.timedOut());
  }

  private static PromotionService.Delivery issuedDelivery(
      org.sqlite.SQLiteDataSource dataSource, long accountId) {
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    try {
      TransactionBoundary<PromotionRepositoryScope> transactions =
          new JpaTransactionBoundary<>(factory, JpaPromotionRepositoryScope::new);
      SessionManager session = new SessionManager();
      long generation = session.beginLoginAttempt();
      session.establishIfCurrent(
          generation, new AuthenticatedPrincipal(accountId, UserRole.CUSTOMER));
      var service =
          new PromotionService(
              transactions,
              session,
              Clock.fixed(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("America/Edmonton")),
              new Random(2));
      return service
          .markPresented(service.pendingForCurrentCustomer(generation).orElseThrow())
          .orElseThrow();
    } finally {
      factory.close();
    }
  }

  private static void awaitRelease(CountDownLatch release) {
    try {
      if (!release.await(5, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Test did not release the receipt writer");
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while awaiting the test release", exception);
    }
  }
}
