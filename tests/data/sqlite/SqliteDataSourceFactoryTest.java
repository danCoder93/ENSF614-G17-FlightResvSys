package data.sqlite;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class SqliteDataSourceFactoryTest {
  @Test
  void createsConfiguredDatabaseAndEnablesForeignKeysOnEachConnection(@TempDir Path tempDir)
      throws Exception {
    Path databasePath = tempDir.resolve("nested/flight-reservation.db");
    DatabaseSettings settings =
        DatabaseSettings.resolve(Map.of("FLIGHT_RESV_DB_PATH", databasePath.toString()), tempDir);
    SQLiteDataSource dataSource = SqliteDataSourceFactory.create(settings);

    assertFalse(databasePath.toFile().exists(), "The factory should open SQLite lazily.");

    try (Connection firstConnection = dataSource.getConnection()) {
      assertEquals(1, foreignKeysPragma(firstConnection));
    }
    try (Connection secondConnection = dataSource.getConnection()) {
      assertEquals(1, foreignKeysPragma(secondConnection));
    }

    assertTrue(databasePath.toFile().isFile());
  }

  private static int foreignKeysPragma(Connection connection) throws Exception {
    try (Statement statement = connection.createStatement();
        ResultSet resultSet = statement.executeQuery("PRAGMA foreign_keys")) {
      assertTrue(resultSet.next());
      return resultSet.getInt(1);
    }
  }
}
