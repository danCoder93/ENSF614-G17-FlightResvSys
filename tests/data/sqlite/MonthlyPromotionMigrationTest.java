package data.sqlite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class MonthlyPromotionMigrationTest {
  @Test
  void freshDatabaseHasMultipleOffersAndAnIdempotentCustomerMonthReceipt(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("fresh-promotions.db")));

    DatabaseMigrator.migrate(dataSource);

    try (Connection connection = dataSource.getConnection()) {
      assertEquals(12, scalar(connection, "SELECT count(*) FROM promotion"));
      assertEquals(12, scalar(connection, "SELECT count(*) FROM promotion WHERE active=1"));
      assertEquals(
          12,
          scalar(
              connection,
              "SELECT count(*) FROM promotion WHERE message LIKE '%Enter % at checkout.%'"));
      assertEquals(
          4,
          scalar(
              connection,
              "SELECT version FROM flyway_schema_history WHERE success=1 ORDER BY installed_rank DESC LIMIT 1"));

      long promotionId = scalar(connection, "SELECT min(promotion_id) FROM promotion");
      long customerId =
          scalar(connection, "SELECT customer_id FROM customer_profile WHERE account_id=1");
      insertMonthlySelection(connection, "2026-12-01", promotionId);
      insertReceipt(connection, "2026-12-01", customerId, "2026-12-01T07:00:00.000Z");
      insertReceiptIdempotently(connection, "2026-12-01", customerId, "2026-12-02T07:00:00.000Z");

      assertEquals(
          1,
          scalar(
              connection,
              "SELECT count(*) FROM customer_promotion_display_receipt WHERE month_start='2026-12-01' AND customer_id="
                  + customerId));
      assertEquals(
          "2026-12-01T07:00:00.000Z",
          text(
              connection,
              "SELECT displayed_at_utc FROM customer_promotion_display_receipt "
                  + "WHERE month_start='2026-12-01' AND customer_id="
                  + customerId));

      assertThrows(
          SQLException.class,
          () -> insertReceipt(connection, "2026-11-01", customerId, "2026-11-01T07:00:00.000Z"));
      assertThrows(
          SQLException.class,
          () -> insertReceipt(connection, "2026-12-01", 999_999, "2026-12-01T07:00:00.000Z"));
    }

    DatabaseMigrator.migrate(dataSource);
    try (Connection connection = dataSource.getConnection()) {
      assertEquals(12, scalar(connection, "SELECT count(*) FROM promotion"));
      assertEquals(10, scalar(connection, "SELECT count(*) FROM user_account"));
    }
  }

  @Test
  void upgradesV3WithoutChangingExistingReservationAndPaymentRows(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(dir.resolve("upgrade-v3.db")));
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target(MigrationVersion.fromVersion("3"))
        .load()
        .migrate();

    int accountsBefore;
    int customersBefore;
    int reservationsBefore;
    int paymentsBefore;
    try (Connection connection = dataSource.getConnection()) {
      accountsBefore = scalar(connection, "SELECT count(*) FROM user_account");
      customersBefore = scalar(connection, "SELECT count(*) FROM customer_profile");
      reservationsBefore = scalar(connection, "SELECT count(*) FROM reservation");
      paymentsBefore = scalar(connection, "SELECT count(*) FROM payment_record");
    }

    DatabaseMigrator.migrate(dataSource);

    try (Connection connection = dataSource.getConnection()) {
      assertEquals(accountsBefore, scalar(connection, "SELECT count(*) FROM user_account"));
      assertEquals(customersBefore, scalar(connection, "SELECT count(*) FROM customer_profile"));
      assertEquals(reservationsBefore, scalar(connection, "SELECT count(*) FROM reservation"));
      assertEquals(paymentsBefore, scalar(connection, "SELECT count(*) FROM payment_record"));
      assertEquals(12, scalar(connection, "SELECT count(*) FROM promotion"));
      assertEquals(0, scalar(connection, "SELECT count(*) FROM pragma_foreign_key_check"));
    }
  }

  private static void insertMonthlySelection(Connection connection, String month, long promotionId)
      throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            "INSERT INTO monthly_promotion_selection(month_start, promotion_id, selected_at_utc) "
                + "VALUES(?, ?, '2026-12-01T07:00:00.000Z')")) {
      statement.setString(1, month);
      statement.setLong(2, promotionId);
      statement.executeUpdate();
    }
  }

  private static void insertReceipt(
      Connection connection, String month, long customerId, String displayedAtUtc)
      throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            "INSERT INTO customer_promotion_display_receipt(month_start, customer_id, displayed_at_utc) "
                + "VALUES(?, ?, ?)")) {
      statement.setString(1, month);
      statement.setLong(2, customerId);
      statement.setString(3, displayedAtUtc);
      statement.executeUpdate();
    }
  }

  private static void insertReceiptIdempotently(
      Connection connection, String month, long customerId, String displayedAtUtc)
      throws SQLException {
    try (PreparedStatement statement =
        connection.prepareStatement(
            "INSERT INTO customer_promotion_display_receipt(month_start, customer_id, displayed_at_utc) "
                + "VALUES(?, ?, ?) ON CONFLICT(month_start, customer_id) DO NOTHING")) {
      statement.setString(1, month);
      statement.setLong(2, customerId);
      statement.setString(3, displayedAtUtc);
      statement.executeUpdate();
    }
  }

  private static int scalar(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      if (!result.next()) {
        throw new IllegalStateException("Expected a scalar result");
      }
      return result.getInt(1);
    }
  }

  private static String text(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      if (!result.next()) {
        throw new IllegalStateException("Expected a text result");
      }
      return result.getString(1);
    }
  }
}
