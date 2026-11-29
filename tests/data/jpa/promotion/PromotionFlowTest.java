package data.jpa.promotion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.application.access.SessionManager;
import business.application.promotion.PromotionService;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.promotion.PromotionRepositoryScope;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class PromotionFlowTest {
  @Test
  void displayReceiptSurvivesRestartAndEachCustomerReceivesTheSharedSelection(@TempDir Path dir)
      throws Exception {
    Path databasePath = dir.resolve("promotion-flow.db");
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(databasePath));
    DatabaseMigrator.migrate(dataSource);
    Clock clock = Clock.fixed(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("America/Edmonton"));
    long promotionId;

    try (Fixture fixture = fixture(dataSource)) {
      SessionManager session = authenticated(1, UserRole.CUSTOMER);
      PromotionService service =
          new PromotionService(fixture.transactions, session, clock, new Random(7));
      var pending = service.pendingForCurrentCustomer(session.generation()).orElseThrow();
      promotionId = pending.promotionId();
      var delivery = service.markPresented(pending).orElseThrow();
      service.persistDelivery(delivery);

      session.clear();
      authenticate(session, 2, UserRole.CUSTOMER);
      var bobPending = service.pendingForCurrentCustomer(session.generation()).orElseThrow();
      assertEquals(promotionId, bobPending.promotionId());
      service.persistDelivery(service.markPresented(bobPending).orElseThrow());
      assertEquals(
          2, scalar(dataSource, "SELECT count(*) FROM customer_promotion_display_receipt"));
    }

    try (Fixture restarted = fixture(dataSource)) {
      SessionManager session = authenticated(1, UserRole.CUSTOMER);
      PromotionService service =
          new PromotionService(restarted.transactions, session, clock, new Random(19));
      assertTrue(service.pendingForCurrentCustomer(session.generation()).isEmpty());
      session.clear();
      authenticate(session, 2, UserRole.CUSTOMER);
      assertTrue(service.pendingForCurrentCustomer(session.generation()).isEmpty());
    }
  }

  @Test
  void firstLocalMonthSelectionSurvivesStalePresentationAndNextMonthSelectsSeparately(
      @TempDir Path dir) throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("month-boundary.db")));
    DatabaseMigrator.migrate(dataSource);
    MutableClock clock =
        new MutableClock(Instant.parse("2027-01-01T00:30:00Z"), ZoneId.of("America/Edmonton"));
    try (Fixture fixture = fixture(dataSource)) {
      SessionManager session = authenticated(1, UserRole.CUSTOMER);
      PromotionService service =
          new PromotionService(fixture.transactions, session, clock, new Random(3));

      var december = service.pendingForCurrentCustomer(session.generation()).orElseThrow();
      assertEquals(YearMonth.of(2026, 12), december.month());
      clock.setInstant(Instant.parse("2027-01-01T08:00:00Z"));
      assertTrue(service.markPresented(december).isEmpty());

      var january = service.pendingForCurrentCustomer(session.generation()).orElseThrow();
      assertEquals(YearMonth.of(2027, 1), january.month());
      var delivery = service.markPresented(january).orElseThrow();
      service.persistDelivery(delivery);
      assertEquals(
          2,
          scalar(
              dataSource,
              "SELECT count(*) FROM monthly_promotion_selection WHERE month_start IN ('2026-12-01','2027-01-01')"));
      assertEquals(
          1, scalar(dataSource, "SELECT count(*) FROM customer_promotion_display_receipt"));
    }
  }

  @Test
  void concurrentConnectionsCommitOnlyOneSelectionForTheMonth(@TempDir Path dir) throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("selection-race.db")));
    DatabaseMigrator.migrate(dataSource);
    Clock clock = Clock.fixed(Instant.parse("2026-12-10T18:00:00Z"), ZoneId.of("America/Edmonton"));
    CountDownLatch bothSelectedCandidates = new CountDownLatch(2);
    RandomGenerator barrierRandom =
        new Random(1) {
          @Override
          public int nextInt(int bound) {
            bothSelectedCandidates.countDown();
            try {
              if (!bothSelectedCandidates.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("Both connections did not reach candidate selection");
              }
            } catch (InterruptedException exception) {
              Thread.currentThread().interrupt();
              throw new IllegalStateException(exception);
            }
            return 0;
          }
        };

    try (Fixture fixture = fixture(dataSource);
        var otherFactory = JpaBootstrap.createEntityManagerFactory(dataSource);
        var executor = Executors.newFixedThreadPool(2)) {
      TransactionBoundary<PromotionRepositoryScope> otherTransactions =
          new JpaTransactionBoundary<>(otherFactory, JpaPromotionRepositoryScope::new);
      SessionManager aliceSession = authenticated(1, UserRole.CUSTOMER);
      SessionManager bobSession = authenticated(2, UserRole.CUSTOMER);
      PromotionService alice =
          new PromotionService(fixture.transactions, aliceSession, clock, barrierRandom);
      PromotionService bob =
          new PromotionService(otherTransactions, bobSession, clock, barrierRandom);

      var aliceResult =
          executor.submit(() -> alice.pendingForCurrentCustomer(aliceSession.generation()));
      var bobResult = executor.submit(() -> bob.pendingForCurrentCustomer(bobSession.generation()));
      var alicePending = aliceResult.get(10, TimeUnit.SECONDS).orElseThrow();
      var bobPending = bobResult.get(10, TimeUnit.SECONDS).orElseThrow();

      assertEquals(alicePending.promotionId(), bobPending.promotionId());
      assertEquals(1, scalar(dataSource, "SELECT count(*) FROM monthly_promotion_selection"));
    }
  }

  private static Fixture fixture(SQLiteDataSource dataSource) {
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    TransactionBoundary<PromotionRepositoryScope> transactions =
        new JpaTransactionBoundary<>(factory, JpaPromotionRepositoryScope::new);
    return new Fixture(factory, transactions);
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

  private record Fixture(
      EntityManagerFactory factory, TransactionBoundary<PromotionRepositoryScope> transactions)
      implements AutoCloseable {
    @Override
    public void close() {
      factory.close();
    }
  }

  private static final class MutableClock extends Clock {
    private Instant instant;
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
}
