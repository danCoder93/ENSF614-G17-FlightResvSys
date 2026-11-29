package data.jpa.promotion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.promotion.MonthlyPromotionSelection;
import business.domain.promotion.PromotionDelivery;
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
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JpaPromotionRepositoryTest {
  @Test
  void eligibleQueryHonorsInclusiveDateBoundsAndDisabledContent(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("eligible-promotions.db"))) {
      List<Long> ids =
          fixture.transactions.execute(
              scope ->
                  scope.promotions().findEligible(LocalDate.parse("2026-12-15")).stream()
                      .map(promotion -> promotion.promotionId())
                      .toList());
      long firstId = ids.getFirst();
      long lastId = ids.getLast();
      try (Connection connection = fixture.dataSource.getConnection();
          Statement disableAll = connection.createStatement()) {
        disableAll.executeUpdate("UPDATE promotion SET active=0");
      }
      try (Connection connection = fixture.dataSource.getConnection();
          PreparedStatement statement =
              connection.prepareStatement(
                  "UPDATE promotion SET active=1, active_from='2026-12-01', active_until='2026-12-31' "
                      + "WHERE promotion_id=?")) {
        statement.setLong(1, firstId);
        statement.executeUpdate();
      }

      var repository = fixture.transactions;
      int firstBoundaryCount =
          repository.execute(
              scope -> scope.promotions().findEligible(LocalDate.parse("2026-12-01")).size());
      int lastBoundaryCount =
          repository.execute(
              scope -> scope.promotions().findEligible(LocalDate.parse("2026-12-31")).size());
      boolean absentBeforeWindow =
          repository.execute(
              scope ->
                  scope.promotions().findEligible(LocalDate.parse("2026-11-30")).stream()
                      .noneMatch(promotion -> promotion.promotionId() == firstId));
      boolean absentAfterWindow =
          repository.execute(
              scope ->
                  scope.promotions().findEligible(LocalDate.parse("2027-01-01")).stream()
                      .noneMatch(promotion -> promotion.promotionId() == firstId));
      boolean disabledExcluded =
          repository.execute(
              scope ->
                  scope.promotions().findEligible(LocalDate.parse("2026-12-15")).stream()
                      .noneMatch(promotion -> promotion.promotionId() == lastId));
      assertEquals(1, firstBoundaryCount);
      assertEquals(1, lastBoundaryCount);
      assertTrue(absentBeforeWindow);
      assertTrue(absentAfterWindow);
      assertTrue(disabledExcluded);
    }
  }

  @Test
  void selectionAndDisplayReceiptRoundTripAndKeepTheFirstDisplayInstant(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("promotion-receipt.db"))) {
      YearMonth month = YearMonth.of(2026, 12);
      Instant selectedAt = Instant.parse("2026-12-01T07:00:00Z");
      Instant displayedAt = Instant.parse("2026-12-01T07:03:00Z");
      long customerId =
          fixture.transactions.execute(
              scope -> scope.customers().findByAccountId(1).orElseThrow().customerId());

      fixture.transactions.execute(
          scope -> {
            var promotion =
                scope.promotions().findEligible(LocalDate.parse("2026-12-01")).getFirst();
            scope.selections().insert(new MonthlyPromotionSelection(month, promotion, selectedAt));
            var saved = scope.selections().find(month).orElseThrow();
            assertEquals(promotion, saved.promotion());
            assertEquals(selectedAt, saved.selectedAtUtc());
            assertTrue(!scope.receipts().exists(customerId, month));
            scope.receipts().insert(new PromotionDelivery(1, customerId, month, 1, displayedAt));
            scope
                .receipts()
                .insert(
                    new PromotionDelivery(
                        1, customerId, month, 2, Instant.parse("2026-12-02T07:00:00Z")));
            assertTrue(scope.receipts().exists(customerId, month));
            return null;
          });

      try (Connection connection = fixture.dataSource.getConnection();
          PreparedStatement statement =
              connection.prepareStatement(
                  "SELECT displayed_at_utc FROM customer_promotion_display_receipt "
                      + "WHERE month_start='2026-12-01' AND customer_id=?")) {
        statement.setLong(1, customerId);
        try (ResultSet result = statement.executeQuery()) {
          assertTrue(result.next());
          assertEquals("2026-12-01T07:03:00.000Z", result.getString(1));
          assertTrue(!result.next());
        }
      }
    }
  }

  private static Fixture fixture(Path databasePath) throws Exception {
    var dataSource = SqliteDataSourceFactory.create(new DatabaseSettings(databasePath));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory entityManagerFactory = JpaBootstrap.createEntityManagerFactory(dataSource);
    TransactionBoundary<PromotionRepositoryScope> transactions =
        new JpaTransactionBoundary<>(entityManagerFactory, JpaPromotionRepositoryScope::new);
    return new Fixture(dataSource, entityManagerFactory, transactions);
  }

  private record Fixture(
      org.sqlite.SQLiteDataSource dataSource,
      EntityManagerFactory entityManagerFactory,
      TransactionBoundary<PromotionRepositoryScope> transactions)
      implements AutoCloseable {
    @Override
    public void close() {
      entityManagerFactory.close();
    }
  }
}
