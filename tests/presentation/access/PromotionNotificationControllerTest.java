package presentation.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.application.promotion.PromotionService;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import business.interfaces.promotion.PromotionRepositoryScope;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.jpa.promotion.JpaPromotionRepositoryScope;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class PromotionNotificationControllerTest {
  @Test
  void idleListenerDefersPromotionSubmissionUntilAllTaskListenersSeeIdle(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("listener-order.db")));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    TransactionBoundary<PromotionRepositoryScope> transactions =
        new JpaTransactionBoundary<>(factory, JpaPromotionRepositoryScope::new);
    var lookupStarted = new CountDownLatch(1);
    var releaseLookup = new CountDownLatch(1);
    var delayFirstLookup = new AtomicBoolean(true);
    TransactionBoundary<PromotionRepositoryScope> delayedTransactions =
        new TransactionBoundary<>() {
          @Override
          public <T> T execute(TransactionWork<PromotionRepositoryScope, T> work) {
            if (delayFirstLookup.compareAndSet(true, false)) {
              lookupStarted.countDown();
              awaitRelease(releaseLookup);
            }
            return transactions.execute(work);
          }
        };
    SessionManager session = authenticated(1, UserRole.CUSTOMER);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService ioWorker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "promotion-listener-order-worker");
              workerThread.set(thread);
              return thread;
            });
    AccessTasks tasks = new AccessTasks(session, ioWorker, false);
    PromotionService service =
        new PromotionService(
            delayedTransactions,
            session,
            new MutableClock(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("UTC")),
            new Random(3));
    PromotionDeliveryQueue queue =
        new PromotionDeliveryQueue(
            ioWorker, () -> Thread.currentThread() == workerThread.get(), service::persistDelivery);
    var profileLoadStarted = new CountDownLatch(1);
    var releaseProfileLoad = new CountDownLatch(1);
    var frameTaskState = new AtomicReference<AccessTasks.State>();
    AtomicReference<PromotionNotificationController> controllerRef = new AtomicReference<>();
    SwingUtilities.invokeAndWait(
        () -> {
          PromotionNotificationController.View view =
              new PromotionNotificationController.View() {
                @Override
                public boolean canShow() {
                  return false;
                }

                @Override
                public void show(
                    PromotionService.PendingPromotion pending,
                    Runnable onVisible,
                    Runnable onDismissed) {}

                @Override
                public void close() {}
              };
          PromotionNotificationController controller =
              new PromotionNotificationController(
                  service, session, tasks, queue, Clock.systemUTC(), view, ignored -> {});
          controllerRef.set(controller);
          // AccessFrame registers its state listener after the controller's listener.
          tasks.addStateListener(frameTaskState::set);
          assertTrue(
              tasks.submit(
                  session.generation(),
                  false,
                  () -> {
                    profileLoadStarted.countDown();
                    awaitRelease(releaseProfileLoad);
                    return null;
                  },
                  ignored -> {},
                  failure -> {},
                  () -> {}));
          controller.onSessionReady();
        });

    try {
      assertTrue(profileLoadStarted.await(5, TimeUnit.SECONDS));
      releaseProfileLoad.countDown();
      assertTrue(lookupStarted.await(5, TimeUnit.SECONDS));
      SwingUtilities.invokeAndWait(
          () -> {
            assertTrue(tasks.isBusy());
            assertTrue(frameTaskState.get().busy());
          });
    } finally {
      releaseProfileLoad.countDown();
      releaseLookup.countDown();
      SwingUtilities.invokeAndWait(controllerRef.get()::suspendPresentation);
      assertTrue(tasks.awaitIdle(Duration.ofSeconds(5)));
      tasks.close();
      queue.drainAndClose(Duration.ofSeconds(5));
      ioWorker.shutdown();
      assertTrue(ioWorker.awaitTermination(5, TimeUnit.SECONDS));
      factory.close();
    }
  }

  @Test
  void hiddenDecemberOfferIsDiscardedBeforeJanuaryPresentation(@TempDir Path dir) throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("controller-rollover.db")));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    TransactionBoundary<PromotionRepositoryScope> transactions =
        new JpaTransactionBoundary<>(factory, JpaPromotionRepositoryScope::new);
    SessionManager session = authenticated(1, UserRole.CUSTOMER);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService ioWorker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "promotion-controller-rollover-worker");
              workerThread.set(thread);
              return thread;
            });
    AccessTasks tasks = new AccessTasks(session, ioWorker, false);
    MutableClock clock =
        new MutableClock(Instant.parse("2026-12-31T18:00:00Z"), ZoneId.of("America/Edmonton"));
    PromotionService service = new PromotionService(transactions, session, clock, new Random(3));
    PromotionDeliveryQueue queue =
        new PromotionDeliveryQueue(
            ioWorker, () -> Thread.currentThread() == workerThread.get(), service::persistDelivery);
    FakeView view = new FakeView();
    view.canShow = false;
    var controllerRef = new AtomicReference<PromotionNotificationController>();
    SwingUtilities.invokeAndWait(
        () ->
            controllerRef.set(
                new PromotionNotificationController(
                    service, session, tasks, queue, clock, view, ignored -> {})));
    PromotionNotificationController controller = controllerRef.get();
    try {
      SwingUtilities.invokeAndWait(controller::onSessionReady);
      assertTrue(tasks.awaitIdle(Duration.ofSeconds(5)));
      assertEquals(0, view.showCount);

      clock.setInstant(Instant.parse("2027-01-01T08:00:00Z"));
      SwingUtilities.invokeAndWait(controller::onMonthTick);
      view.canShow = true;
      SwingUtilities.invokeAndWait(controller::onFocusRegained);

      assertTrue(view.firstShown.await(5, TimeUnit.SECONDS));
      assertEquals(YearMonth.of(2027, 1), view.lastShownMonth);
      SwingUtilities.invokeAndWait(view::fireVisible);
      var flushed = queue.flush(Duration.ofSeconds(5));
      assertEquals(0, flushed.failed());
      assertEquals(
          1,
          scalar(
              dataSource,
              "SELECT count(*) FROM customer_promotion_display_receipt WHERE month_start = '2027-01-01'"));
      assertEquals(
          0,
          scalar(
              dataSource,
              "SELECT count(*) FROM customer_promotion_display_receipt WHERE month_start = '2026-12-01'"));
    } finally {
      SwingUtilities.invokeAndWait(controller::suspendPresentation);
      tasks.close();
      queue.drainAndClose(Duration.ofSeconds(5));
      ioWorker.shutdown();
      assertTrue(ioWorker.awaitTermination(5, TimeUnit.SECONDS));
      factory.close();
    }
  }

  @Test
  void failedReceiptRetriesForOriginalCustomerAfterLogoutAndAnotherLogin(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("controller-retry.db")));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    TransactionBoundary<PromotionRepositoryScope> transactions =
        new JpaTransactionBoundary<>(factory, JpaPromotionRepositoryScope::new);
    SessionManager session = authenticated(1, UserRole.CUSTOMER);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService ioWorker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "promotion-controller-retry-worker");
              workerThread.set(thread);
              return thread;
            });
    AccessTasks tasks = new AccessTasks(session, ioWorker, false);
    MutableClock clock =
        new MutableClock(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("America/Edmonton"));
    PromotionService service = new PromotionService(transactions, session, clock, new Random(3));
    AtomicInteger writes = new AtomicInteger();
    AtomicLong originalCustomerId = new AtomicLong();
    CountDownLatch retryStarted = new CountDownLatch(1);
    CountDownLatch releaseRetry = new CountDownLatch(1);
    CountDownLatch firstReceiptFailure = new CountDownLatch(1);
    PromotionDeliveryQueue queue =
        new PromotionDeliveryQueue(
            ioWorker,
            () -> Thread.currentThread() == workerThread.get(),
            delivery -> {
              originalCustomerId.set(delivery.customerId());
              if (writes.getAndIncrement() == 0) {
                throw new IllegalStateException("simulated temporary storage failure");
              }
              retryStarted.countDown();
              awaitRelease(releaseRetry);
              service.persistDelivery(delivery);
            });
    queue.addStateListener(
        state -> {
          if (state.failed() > 0) {
            firstReceiptFailure.countDown();
          }
        });
    FakeView view = new FakeView();
    var controllerRef = new AtomicReference<PromotionNotificationController>();
    SwingUtilities.invokeAndWait(
        () ->
            controllerRef.set(
                new PromotionNotificationController(
                    service, session, tasks, queue, clock, view, ignored -> {})));
    PromotionNotificationController controller = controllerRef.get();
    try {
      SwingUtilities.invokeAndWait(controller::onSessionReady);
      assertTrue(view.firstShown.await(5, TimeUnit.SECONDS));
      SwingUtilities.invokeAndWait(view::fireVisible);
      assertTrue(firstReceiptFailure.await(5, TimeUnit.SECONDS));
      assertEquals(1, queue.state().failed());
      SwingUtilities.invokeAndWait(view::dismissVisible);
      SwingUtilities.invokeAndWait(controller::suspendPresentation);

      session.clear();
      authenticate(session, 2, UserRole.CUSTOMER);
      view.prepareNextShow();
      SwingUtilities.invokeAndWait(controller::onSessionReady);
      assertTrue(retryStarted.await(5, TimeUnit.SECONDS));
      SwingUtilities.invokeAndWait(
          () -> {
            controller.onFocusRegained();
            controller.onMonthTick();
          });
      assertEquals(1, view.showCount);
      releaseRetry.countDown();
      assertTrue(view.nextShown.await(5, TimeUnit.SECONDS));
      var retry = queue.flush(Duration.ofSeconds(5));

      assertEquals(0, retry.failed());
      assertEquals(
          originalCustomerId.get(),
          scalar(
              dataSource,
              "SELECT customer_id FROM customer_promotion_display_receipt ORDER BY displayed_at_utc LIMIT 1"));
      assertEquals(2, writes.get());
      SwingUtilities.invokeAndWait(view::dismissBeforeVisible);
    } finally {
      releaseRetry.countDown();
      SwingUtilities.invokeAndWait(controller::suspendPresentation);
      tasks.close();
      queue.drainAndClose(Duration.ofSeconds(5));
      ioWorker.shutdown();
      assertTrue(ioWorker.awaitTermination(5, TimeUnit.SECONDS));
      factory.close();
    }
  }

  @Test
  void checksPromotionsAfterInitialProfileLoadFails(@TempDir Path dir) throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("controller-busy.db")));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    TransactionBoundary<PromotionRepositoryScope> transactions =
        new JpaTransactionBoundary<>(factory, JpaPromotionRepositoryScope::new);
    SessionManager session = authenticated(1, UserRole.CUSTOMER);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService ioWorker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "promotion-controller-busy-worker");
              workerThread.set(thread);
              return thread;
            });
    AccessTasks tasks = new AccessTasks(session, ioWorker, false);
    var started = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    assertTrue(
        tasks.submit(
            session.generation(),
            false,
            () -> {
              started.countDown();
              awaitRelease(release);
              throw new IllegalStateException("simulated initial profile load failure");
            },
            ignored -> {},
            failure -> {},
            () -> {}));
    assertTrue(started.await(5, TimeUnit.SECONDS));

    MutableClock clock =
        new MutableClock(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("America/Edmonton"));
    PromotionService service = new PromotionService(transactions, session, clock, new Random(3));
    PromotionDeliveryQueue queue =
        new PromotionDeliveryQueue(
            ioWorker, () -> Thread.currentThread() == workerThread.get(), service::persistDelivery);
    FakeView view = new FakeView();
    AtomicReference<PromotionNotificationController> controllerRef = new AtomicReference<>();
    SwingUtilities.invokeAndWait(
        () ->
            controllerRef.set(
                new PromotionNotificationController(
                    service, session, tasks, queue, clock, view, ignored -> {})));
    PromotionNotificationController controller = controllerRef.get();
    try {
      SwingUtilities.invokeAndWait(controller::onSessionReady);
      assertEquals(0, view.showCount);
      release.countDown();
      assertTrue(tasks.awaitIdle(Duration.ofSeconds(5)));
      assertTrue(view.firstShown.await(5, TimeUnit.SECONDS));
      assertEquals(1, view.showCount);
    } finally {
      release.countDown();
      SwingUtilities.invokeAndWait(controller::suspendPresentation);
      tasks.close();
      queue.drainAndClose(Duration.ofSeconds(5));
      ioWorker.shutdown();
      assertTrue(ioWorker.awaitTermination(5, TimeUnit.SECONDS));
      factory.close();
    }
  }

  @Test
  void onlyVisibleNotificationsPersistReceiptsAndVisibilityDoesNotWaitForDismissal(
      @TempDir Path dir) throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("controller-flow.db")));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    TransactionBoundary<PromotionRepositoryScope> transactions =
        new JpaTransactionBoundary<>(factory, JpaPromotionRepositoryScope::new);
    SessionManager session = authenticated(1, UserRole.CUSTOMER);
    var workerThread = new AtomicReference<Thread>();
    ExecutorService ioWorker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread thread = new Thread(task, "promotion-controller-test-worker");
              workerThread.set(thread);
              return thread;
            });
    AccessTasks tasks = new AccessTasks(session, ioWorker, false);
    MutableClock clock =
        new MutableClock(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("America/Edmonton"));
    PromotionService service = new PromotionService(transactions, session, clock, new Random(3));
    PromotionDeliveryQueue queue =
        new PromotionDeliveryQueue(
            ioWorker, () -> Thread.currentThread() == workerThread.get(), service::persistDelivery);
    FakeView view = new FakeView();
    var controllerRef = new AtomicReference<PromotionNotificationController>();
    SwingUtilities.invokeAndWait(
        () ->
            controllerRef.set(
                new PromotionNotificationController(
                    service, session, tasks, queue, clock, view, ignored -> {})));
    PromotionNotificationController controller = controllerRef.get();
    try {
      SwingUtilities.invokeAndWait(controller::onSessionReady);
      assertTrue(view.firstShown.await(5, TimeUnit.SECONDS));
      assertEquals(
          0, scalar(dataSource, "SELECT count(*) FROM customer_promotion_display_receipt"));

      SwingUtilities.invokeAndWait(view::fireVisible);
      var flush = queue.flush(Duration.ofSeconds(5));
      assertEquals(0, flush.failed());
      assertEquals(
          1, scalar(dataSource, "SELECT count(*) FROM customer_promotion_display_receipt"));
      assertTrue(view.open);
      view.prepareNextShow();
      clock.setInstant(Instant.parse("2027-01-01T08:00:00Z"));
      SwingUtilities.invokeAndWait(controller::onMonthTick);
      assertEquals(1, view.showCount);
      SwingUtilities.invokeAndWait(view::dismissVisible);
      assertTrue(view.nextShown.await(5, TimeUnit.SECONDS));
      assertEquals(2, view.showCount);
      SwingUtilities.invokeAndWait(view::fireVisible);
      queue.flush(Duration.ofSeconds(5));
      assertEquals(
          2, scalar(dataSource, "SELECT count(*) FROM customer_promotion_display_receipt"));

      SwingUtilities.invokeAndWait(controller::suspendPresentation);
      session.clear();
      authenticate(session, 2, UserRole.CUSTOMER);
      view.prepareNextShow();
      view.canShow = false;
      SwingUtilities.invokeAndWait(controller::onSessionReady);
      assertTrue(tasks.awaitIdle(Duration.ofSeconds(5)));
      assertEquals(2, view.showCount);
      view.canShow = true;
      SwingUtilities.invokeAndWait(
          () -> {
            controller.onFocusRegained();
            controller.onFocusRegained();
          });
      assertTrue(view.nextShown.await(5, TimeUnit.SECONDS));
      assertEquals(3, view.showCount);
      SwingUtilities.invokeAndWait(view::dismissBeforeVisible);
      queue.flush(Duration.ofSeconds(5));
      assertEquals(
          2, scalar(dataSource, "SELECT count(*) FROM customer_promotion_display_receipt"));
    } finally {
      SwingUtilities.invokeAndWait(controller::suspendPresentation);
      tasks.close();
      queue.drainAndClose(Duration.ofSeconds(5));
      ioWorker.shutdown();
      assertTrue(ioWorker.awaitTermination(5, TimeUnit.SECONDS));
      factory.close();
    }
  }

  private static SessionManager authenticated(long accountId, UserRole role) {
    SessionManager session = new SessionManager();
    authenticate(session, accountId, role);
    return session;
  }

  private static void authenticate(SessionManager session, long accountId, UserRole role) {
    long generation = session.beginLoginAttempt();
    session.establishIfCurrent(generation, new AuthenticatedPrincipal(accountId, role));
  }

  private static int scalar(SQLiteDataSource dataSource, String sql) throws Exception {
    try (Connection connection = dataSource.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql);
        ResultSet result = statement.executeQuery()) {
      if (!result.next()) {
        throw new IllegalStateException("Expected a scalar result");
      }
      return result.getInt(1);
    }
  }

  private static void awaitRelease(CountDownLatch release) {
    try {
      if (!release.await(5, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Test did not release the access task");
      }
    } catch (InterruptedException exception) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while awaiting the test release", exception);
    }
  }

  private static final class MutableClock extends Clock {
    private volatile Instant instant;
    private final ZoneId zone;

    private MutableClock(Instant instant, ZoneId zone) {
      this.instant = instant;
      this.zone = zone;
    }

    private void setInstant(Instant instant) {
      this.instant = instant;
    }

    @Override
    public ZoneId getZone() {
      return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return new MutableClock(instant, zone);
    }

    @Override
    public Instant instant() {
      return instant;
    }
  }

  private static final class FakeView implements PromotionNotificationController.View {
    private CountDownLatch firstShown = new CountDownLatch(1);
    private CountDownLatch nextShown = new CountDownLatch(0);
    private Runnable onVisible;
    private Runnable onDismissed;
    private volatile boolean open;
    private volatile boolean canShow = true;
    private int showCount;
    private java.time.YearMonth lastShownMonth;

    @Override
    public boolean canShow() {
      return canShow;
    }

    @Override
    public void show(
        PromotionService.PendingPromotion pending, Runnable onVisible, Runnable onDismissed) {
      this.onVisible = onVisible;
      this.onDismissed = onDismissed;
      lastShownMonth = pending.month();
      open = true;
      showCount++;
      firstShown.countDown();
      nextShown.countDown();
    }

    @Override
    public void close() {
      if (open) {
        open = false;
        onDismissed.run();
      }
    }

    private void fireVisible() {
      onVisible.run();
    }

    private void dismissBeforeVisible() {
      open = false;
      onDismissed.run();
    }

    private void dismissVisible() {
      open = false;
      onDismissed.run();
    }

    private void prepareNextShow() {
      nextShown = new CountDownLatch(1);
    }
  }
}
