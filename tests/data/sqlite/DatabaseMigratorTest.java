package data.sqlite;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseMigratorTest {
  @Test
  void installsCurrentMigrationsAndSeededBaseline(@TempDir Path tempDir) throws Exception {
    DatabaseSettings settings = new DatabaseSettings(tempDir.resolve("initial.db"));
    var dataSource = SqliteDataSourceFactory.create(settings);

    DatabaseMigrator.migrate(dataSource);

    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet result =
            statement.executeQuery(
                "SELECT version FROM flyway_schema_history WHERE success=1 ORDER BY installed_rank DESC LIMIT 1")) {
      result.next();
      assertEquals("4", result.getString(1));
    }
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery("SELECT count(*) FROM customer_profile")) {
      result.next();
      assertEquals(10, result.getInt(1));
    }
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery("SELECT count(*) FROM promotion")) {
      result.next();
      assertEquals(12, result.getInt(1));
    }
  }
}
