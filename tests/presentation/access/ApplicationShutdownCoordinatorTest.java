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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class ApplicationShutdownCoordinatorTest {
  @Test
  void receiptWriteTimeoutKeepsPersistenceOpenUntilTheWriterTerminates(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir);
    PromotionService.Delivery delivery = issuedDelivery(dataSource);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService ioWorker = worker(workerThread);
    var tasks = new AccessTasks(new SessionManager(), ioWorker, false);
    var writerStarted = new CountDownLatch(1);
    var releaseWriter = new CountDownLatch(1);
    var deliveries =
        new PromotionDeliveryQueue(
            ioWorker,
            () -> Thread.currentThread() == workerThread.get(),
            ignored -> {
              writerStarted.countDown();
              awaitRelease(releaseWriter);
            });
    deliveries.enqueue(delivery);
    assertTrue(writerStarted.await(5, TimeUnit.SECONDS));
    AtomicBoolean persistenceClosed = new AtomicBoolean();
    var progress = new CountDownLatch(1);
    var coordinator =
        new ApplicationShutdownCoordinator(
            tasks,
            deliveries,
            ioWorker,
            () -> Thread.currentThread() == workerThread.get(),
            () -> persistenceClosed.set(true));
    ExecutorService lifecycle = Executors.newSingleThreadExecutor();
    try {
      var result =
          lifecycle.submit(
              () -> coordinator.shutdown(Duration.ZERO, ignored -> progress.countDown()));
      assertTrue(progress.await(5, TimeUnit.SECONDS));
      assertFalse(persistenceClosed.get());

      releaseWriter.countDown();
      var shutdown = result.get(5, TimeUnit.SECONDS);
      assertTrue(shutdown.receiptDrain().timedOut());
      assertTrue(shutdown.workerTerminated());
      assertTrue(persistenceClosed.get());
    } finally {
      releaseWriter.countDown();
      lifecycle.shutdownNow();
      assertTrue(lifecycle.awaitTermination(5, TimeUnit.SECONDS));
    }
  }

  @Test
  void shutdownClosesPersistenceAfterSuccessfulAndFailedReceiptAttempts(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir);
    PromotionService.Delivery delivery = issuedDelivery(dataSource);
    for (boolean failWrite : new boolean[] {false, true}) {
      var workerThread = new AtomicReference<Thread>();
      ExecutorService ioWorker = worker(workerThread);
      var tasks = new AccessTasks(new SessionManager(), ioWorker, false);
      AtomicBoolean persistenceClosed = new AtomicBoolean();
      var deliveries =
          new PromotionDeliveryQueue(
              ioWorker,
              () -> Thread.currentThread() == workerThread.get(),
              ignored -> {
                if (failWrite) {
                  throw new IllegalStateException("simulated persistence failure");
                }
              });
      deliveries.enqueue(delivery);
      var coordinator =
          new ApplicationShutdownCoordinator(
              tasks,
              deliveries,
              ioWorker,
              () -> Thread.currentThread() == workerThread.get(),
              () -> persistenceClosed.set(true));
      var shutdown = coordinator.shutdown(Duration.ofSeconds(5), ignored -> {});
      assertTrue(shutdown.workerTerminated());
      assertTrue(persistenceClosed.get());
      if (failWrite) {
        assertEquals(1, shutdown.receiptDrain().failed());
      } else {
        assertEquals(1, shutdown.receiptDrain().saved());
      }
    }
  }

  @Test
  void doesNotClosePersistenceUntilActiveSharedWorkerHasTerminated() throws Exception {
    var session = new SessionManager();
    long generation = session.beginLoginAttempt();
    var workerThread = new AtomicReference<Thread>();
    ExecutorService ioWorker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "application-shutdown-test-io");
              workerThread.set(thread);
              return thread;
            });
    var tasks = new AccessTasks(session, ioWorker, false);
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    assertTrue(
        tasks.submit(
            generation,
            false,
            () -> {
              started.countDown();
              awaitRelease(release);
              return null;
            },
            ignored -> {},
            failure -> {},
            () -> {}));
    assertTrue(started.await(5, TimeUnit.SECONDS));

    var deliveries =
        new PromotionDeliveryQueue(
            ioWorker, () -> Thread.currentThread() == workerThread.get(), ignored -> {});
    var persistenceClosed = new AtomicBoolean();
    var progress = new CountDownLatch(1);
    var coordinator =
        new ApplicationShutdownCoordinator(
            tasks,
            deliveries,
            ioWorker,
            () -> Thread.currentThread() == workerThread.get(),
            () -> persistenceClosed.set(true));
    ExecutorService lifecycle = Executors.newSingleThreadExecutor();
    try {
      var result =
          lifecycle.submit(
              () -> coordinator.shutdown(Duration.ZERO, ignored -> progress.countDown()));
      assertTrue(progress.await(5, TimeUnit.SECONDS));
      assertFalse(persistenceClosed.get());

      release.countDown();
      var shutdown = result.get(5, TimeUnit.SECONDS);
      assertFalse(shutdown.accessIdleBeforeDeadline());
      assertTrue(shutdown.workerTerminated());
      assertTrue(persistenceClosed.get());
      assertTrue(ioWorker.isShutdown());
    } finally {
      release.countDown();
      lifecycle.shutdownNow();
      assertTrue(lifecycle.awaitTermination(5, TimeUnit.SECONDS));
    }
  }

  private static void awaitRelease(CountDownLatch release) {
    try {
      if (!release.await(5, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Test did not release the application worker");
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while awaiting the test release", exception);
    }
  }

  private static SQLiteDataSource dataSource(Path dir) throws java.io.IOException {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("shutdown-receipt.db")));
    DatabaseMigrator.migrate(dataSource);
    return dataSource;
  }

  private static PromotionService.Delivery issuedDelivery(SQLiteDataSource dataSource) {
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    try {
      TransactionBoundary<PromotionRepositoryScope> transactions =
          new JpaTransactionBoundary<>(factory, JpaPromotionRepositoryScope::new);
      SessionManager session = new SessionManager();
      long generation = session.beginLoginAttempt();
      session.establishIfCurrent(generation, new AuthenticatedPrincipal(1, UserRole.CUSTOMER));
      var service =
          new PromotionService(
              transactions,
              session,
              Clock.fixed(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("America/Edmonton")),
              new Random(1));
      var pending = service.pendingForCurrentCustomer(generation).orElseThrow();
      return service.markPresented(pending).orElseThrow();
    } finally {
      factory.close();
    }
  }

  private static ExecutorService worker(AtomicReference<Thread> workerThread) {
    return Executors.newSingleThreadExecutor(
        task -> {
          Thread thread = new Thread(task, "application-shutdown-receipt-worker");
          workerThread.set(thread);
          return thread;
        });
  }
}
