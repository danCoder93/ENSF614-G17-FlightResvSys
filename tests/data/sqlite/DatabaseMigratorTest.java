package data.sqlite;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseMigratorTest {
  @Test
  void acceptsAnInitiallyEmptyMigrationLocation(@TempDir Path tempDir) throws Exception {
    DatabaseSettings settings = new DatabaseSettings(tempDir.resolve("empty.db"));

    assertDoesNotThrow(() -> DatabaseMigrator.migrate(SqliteDataSourceFactory.create(settings)));
  }
}
