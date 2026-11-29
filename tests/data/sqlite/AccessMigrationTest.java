package data.sqlite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class AccessMigrationTest {
  @Test
  void upgradesPopulatedV2WithoutChangingIdsCredentialsOrReservationHistory(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir.resolve("upgrade.db"));
    migrateToV2(dataSource);
    List<String> reservationRows;
    List<String> revisionRows;
    List<String> paymentRows;
    try (Connection connection = dataSource.getConnection()) {
      execute(
          connection,
          "UPDATE customer_profile SET contact_email='Preserved@Example.Test' "
              + "WHERE account_id=1");
      reservationRows =
          rows(connection, "SELECT reservation_id, customer_id, status FROM reservation");
      revisionRows =
          rows(connection, "SELECT reservation_id, revision_no, action FROM reservation_revision");
      paymentRows =
          rows(connection, "SELECT payment_id, reservation_id, status FROM payment_record");
    }

    DatabaseMigrator.migrate(dataSource);
    DatabaseMigrator.migrate(dataSource);

    try (Connection connection = dataSource.getConnection()) {
      assertEquals(10, scalar(connection, "SELECT count(*) FROM user_account"));
      assertEquals(10, scalar(connection, "SELECT count(*) FROM customer_profile"));
      assertEquals(4, scalar(connection, "SELECT count(*) FROM staff_profile"));
      assertEquals(
          "avery.morgan@flight-resv.test",
          text(connection, "SELECT email_normalized FROM user_account WHERE account_id=1"));
      assertEquals(
          "taylor.brooks@flight-resv.test",
          text(connection, "SELECT email_normalized FROM user_account WHERE account_id=4"));
      assertEquals(
          "Taylor", text(connection, "SELECT first_name FROM customer_profile WHERE account_id=4"));
      assertEquals(
          "Preserved@Example.Test",
          text(connection, "SELECT contact_email FROM customer_profile WHERE account_id=1"));
      assertEquals(
          "pbkdf2-sha256$600000$SODtewgvYQhz7ve24UpAyg$A3ek6cBaywcDMJ7VvuZcvkXaT6N2LqWp8bjMvzd0ScE",
          text(connection, "SELECT password_verifier FROM user_account WHERE account_id=4"));
      assertEquals(
          "EMP-000004",
          text(connection, "SELECT employee_number FROM staff_profile WHERE account_id=4"));
      assertEquals(
          "EMP-000005",
          text(connection, "SELECT employee_number FROM staff_profile WHERE account_id=5"));
      assertEquals(
          reservationRows,
          rows(connection, "SELECT reservation_id, customer_id, status FROM reservation"));
      assertEquals(
          revisionRows,
          rows(connection, "SELECT reservation_id, revision_no, action FROM reservation_revision"));
      assertEquals(
          paymentRows,
          rows(connection, "SELECT payment_id, reservation_id, status FROM payment_record"));
      assertEquals(0, foreignKeyViolations(connection));
      assertEquals(1, scalar(connection, "PRAGMA foreign_keys"));
    }
  }

  @Test
  void migrationPreservesCustomizedSeedCredentialAndContactValues(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir.resolve("customized.db"));
    migrateToV2(dataSource);
    try (Connection connection = dataSource.getConnection()) {
      execute(
          connection,
          "UPDATE user_account SET password_verifier='custom-verifier-fixture' WHERE account_id=1");
      execute(
          connection,
          "UPDATE customer_profile SET contact_email='Custom@Example.Test' WHERE account_id=1");
    }

    DatabaseMigrator.migrate(dataSource);

    try (Connection connection = dataSource.getConnection()) {
      assertEquals(
          "custom-verifier-fixture",
          text(connection, "SELECT password_verifier FROM user_account WHERE account_id=1"));
      assertEquals(
          "Custom@Example.Test",
          text(connection, "SELECT contact_email FROM customer_profile WHERE account_id=1"));
    }
  }

  @Test
  void rejectsMalformedAndWhitespaceContactEmailsBeforeRecordingVersionThree(@TempDir Path dir)
      throws Exception {
    String[] invalidEmails = {
      "'person@bad!.test'",
      "'person name@example.test'",
      "'person'||char(28)||'@example.test'",
      "'person'||char(8195)||'@example.test'"
    };

    for (int index = 0; index < invalidEmails.length; index++) {
      SQLiteDataSource dataSource = dataSource(dir.resolve("invalid-contact-" + index + ".db"));
      migrateToV2(dataSource);
      try (Connection connection = dataSource.getConnection()) {
        execute(
            connection,
            "UPDATE customer_profile SET contact_email="
                + invalidEmails[index]
                + " WHERE account_id=1");
      }

      RuntimeException failure =
          assertThrows(RuntimeException.class, () -> DatabaseMigrator.migrate(dataSource));

      assertTrue(causeMessages(failure).contains("invalid customer contact email"));
      try (Connection connection = dataSource.getConnection()) {
        assertEquals(
            2,
            scalar(
                connection,
                "SELECT version FROM flyway_schema_history WHERE success=1 "
                    + "ORDER BY installed_rank DESC LIMIT 1"));
      }
    }
  }

  @Test
  void preservesRuntimeSupportedUnicodeLoginAndContactEmails(@TempDir Path dir) throws Exception {
    SQLiteDataSource dataSource = dataSource(dir.resolve("non-ascii-login.db"));
    migrateToV2(dataSource);
    try (Connection connection = dataSource.getConnection()) {
      execute(
          connection,
          "UPDATE user_account SET email_normalized='person@éxample.test' WHERE account_id=1");
      execute(
          connection,
          "UPDATE customer_profile SET contact_email='person@éxample.test' WHERE account_id=1");
    }

    DatabaseMigrator.migrate(dataSource);

    try (Connection connection = dataSource.getConnection()) {
      assertEquals(
          "person@éxample.test",
          text(connection, "SELECT email_normalized FROM user_account WHERE account_id=1"));
      assertEquals(
          "person@éxample.test",
          text(connection, "SELECT contact_email FROM customer_profile WHERE account_id=1"));
    }
  }

  @Test
  void rejectsUnlinkedLegacyProfileWithoutRecordingVersionThree(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir.resolve("unlinked-profile.db"));
    migrateToV2(dataSource);
    try (Connection connection = dataSource.getConnection()) {
      execute(
          connection,
          "INSERT INTO customer_profile(account_id, first_name, last_name, contact_email, "
              + "created_at_utc) VALUES(NULL, 'Legacy', 'Unlinked', 'legacy@example.test', "
              + "'2026-11-01T10:00:00.000Z')");
    }

    RuntimeException failure =
        assertThrows(RuntimeException.class, () -> DatabaseMigrator.migrate(dataSource));

    assertTrue(
        causeMessages(failure)
            .toLowerCase(java.util.Locale.ROOT)
            .contains("unlinked customer profiles"));
    try (Connection connection = dataSource.getConnection()) {
      assertEquals(
          2,
          scalar(
              connection,
              "SELECT version FROM flyway_schema_history WHERE success=1 ORDER BY installed_rank DESC LIMIT 1"));
      assertEquals(4, scalar(connection, "SELECT count(*) FROM customer_profile"));
      assertEquals(
          0,
          scalar(
              connection,
              "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='staff_profile'"));
    }
  }

  @Test
  void rejectsAccountWithoutProfileInsteadOfInventingCustomerData(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir.resolve("orphan-account.db"));
    migrateToV2(dataSource);
    try (Connection connection = dataSource.getConnection()) {
      execute(
          connection,
          "INSERT INTO user_account(account_id,email_normalized,password_verifier,role,created_at_utc) "
              + "VALUES(99,'legacy@example.test','existing-verifier','CUSTOMER',"
              + "'2026-11-01T10:00:00.000Z')");
    }

    RuntimeException failure =
        assertThrows(RuntimeException.class, () -> DatabaseMigrator.migrate(dataSource));

    assertTrue(
        causeMessages(failure)
            .toLowerCase(java.util.Locale.ROOT)
            .contains("accounts without customer profiles"));
    try (Connection connection = dataSource.getConnection()) {
      assertEquals(
          2,
          scalar(
              connection,
              "SELECT version FROM flyway_schema_history WHERE success=1 ORDER BY installed_rank DESC LIMIT 1"));
      assertEquals(6, scalar(connection, "SELECT count(*) FROM user_account"));
      assertEquals(3, scalar(connection, "SELECT count(*) FROM customer_profile"));
      assertEquals(
          0,
          scalar(
              connection,
              "SELECT count(*) FROM sqlite_master WHERE type='table' AND name='staff_profile'"));
    }
  }

  @Test
  void lateDdlFailureRollsBackProfileBackfillsAndDoesNotRecordV3(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir.resolve("rollback.db"));
    migrateToV2(dataSource);
    try (Connection connection = dataSource.getConnection()) {
      execute(connection, "UPDATE customer_profile SET contact_email=NULL WHERE account_id=1");
      execute(connection, "CREATE TABLE staff_profile(sentinel TEXT PRIMARY KEY)");
      execute(connection, "INSERT INTO staff_profile VALUES('unchanged')");
    }

    assertThrows(RuntimeException.class, () -> DatabaseMigrator.migrate(dataSource));

    try (Connection connection = dataSource.getConnection()) {
      assertEquals(
          null, text(connection, "SELECT contact_email FROM customer_profile WHERE account_id=1"));
      assertEquals(3, scalar(connection, "SELECT count(*) FROM customer_profile"));
      assertEquals("unchanged", text(connection, "SELECT sentinel FROM staff_profile"));
      assertEquals(
          2,
          scalar(
              connection,
              "SELECT version FROM flyway_schema_history WHERE success=1 ORDER BY installed_rank DESC LIMIT 1"));
    }
  }

  @Test
  void requiredFieldGuardsRejectInsertAndUpdateAndRemainVisibleInSchema(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir.resolve("guards.db"));
    DatabaseMigrator.migrate(dataSource);

    try (Connection connection = dataSource.getConnection()) {
      assertTrigger(connection, "trg_customer_profile_required_insert");
      assertTrigger(connection, "trg_customer_profile_required_update");
      assertThrows(
          SQLException.class,
          () ->
              execute(
                  connection,
                  "INSERT INTO customer_profile(account_id,first_name,last_name,contact_email,created_at_utc) "
                      + "VALUES(NULL,'A','B','a@example.test','2026-11-01T10:00:00.000Z')"));
      assertThrows(
          SQLException.class,
          () ->
              execute(
                  connection,
                  "INSERT INTO customer_profile(account_id,first_name,last_name,contact_email,created_at_utc) "
                      + "VALUES(90,'A','B',NULL,'2026-11-01T10:00:00.000Z')"));
      assertThrows(
          SQLException.class,
          () ->
              execute(
                  connection,
                  "INSERT INTO customer_profile(account_id,first_name,last_name,contact_email,created_at_utc) "
                      + "VALUES(91,'A','B',' ','2026-11-01T10:00:00.000Z')"));

      assertThrows(
          SQLException.class,
          () ->
              execute(
                  connection, "UPDATE customer_profile SET account_id=NULL WHERE account_id=1"));
      assertThrows(
          SQLException.class,
          () ->
              execute(
                  connection, "UPDATE customer_profile SET contact_email=NULL WHERE account_id=1"));
      assertThrows(
          SQLException.class,
          () ->
              execute(
                  connection, "UPDATE customer_profile SET contact_email='  ' WHERE account_id=1"));
      assertThrows(
          SQLException.class,
          () ->
              execute(
                  connection,
                  "INSERT INTO user_account(email_normalized,password_verifier,role,created_at_utc) "
                      + "SELECT email_normalized,'x','CUSTOMER','2026-11-01T10:00:00.000Z' FROM user_account LIMIT 1"));
      assertEquals(0, foreignKeyViolations(connection));
    }
  }

  @Test
  void storesStableChecksumAndFlywayRejectsAChangedAppliedChecksum(@TempDir Path dir)
      throws Exception {
    SQLiteDataSource dataSource = dataSource(dir.resolve("checksum.db"));
    DatabaseMigrator.migrate(dataSource);
    int recordedChecksum;
    try (Connection connection = dataSource.getConnection()) {
      recordedChecksum =
          scalar(connection, "SELECT checksum FROM flyway_schema_history WHERE version='3'");
      assertNotEquals(0, recordedChecksum);
      execute(connection, "UPDATE flyway_schema_history SET checksum=checksum+1 WHERE version='3'");
    }

    RuntimeException failure =
        assertThrows(RuntimeException.class, () -> configuredFlyway(dataSource).validate());

    assertTrue(failure.getMessage().toLowerCase(java.util.Locale.ROOT).contains("checksum"));
    try (Connection connection = dataSource.getConnection()) {
      assertEquals(
          recordedChecksum + 1,
          scalar(connection, "SELECT checksum FROM flyway_schema_history WHERE version='3'"));
    }
  }

  private static SQLiteDataSource dataSource(Path path) throws Exception {
    return SqliteDataSourceFactory.create(new DatabaseSettings(path));
  }

  private static void migrateToV2(SQLiteDataSource dataSource) {
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target("2")
        .load()
        .migrate();
  }

  private static Flyway configuredFlyway(SQLiteDataSource dataSource) {
    return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load();
  }

  private static void assertTrigger(Connection connection, String triggerName) throws SQLException {
    assertEquals(
        1,
        scalar(
            connection,
            "SELECT count(*) FROM sqlite_master WHERE type='trigger' AND name='"
                + triggerName
                + "'"));
  }

  private static void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.executeUpdate(sql);
    }
  }

  private static int scalar(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      if (!result.next()) {
        throw new SQLException("Scalar query returned no row");
      }
      return result.getInt(1);
    }
  }

  private static String text(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      if (!result.next()) {
        throw new SQLException("Text query returned no row");
      }
      return result.getString(1);
    }
  }

  private static List<String> rows(Connection connection, String sql) throws SQLException {
    List<String> rows = new ArrayList<>();
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      int columns = result.getMetaData().getColumnCount();
      while (result.next()) {
        StringBuilder row = new StringBuilder();
        for (int column = 1; column <= columns; column++) {
          if (column > 1) {
            row.append('|');
          }
          row.append(result.getString(column));
        }
        rows.add(row.toString());
      }
    }
    return rows;
  }

  private static int foreignKeyViolations(Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery("PRAGMA foreign_key_check")) {
      int violations = 0;
      while (result.next()) {
        violations++;
      }
      return violations;
    }
  }

  private static String causeMessages(Throwable failure) {
    StringBuilder messages = new StringBuilder();
    for (Throwable current = failure; current != null; current = current.getCause()) {
      if (current.getMessage() != null) {
        messages.append(current.getMessage()).append('\n');
      }
    }
    return messages.toString();
  }
}
