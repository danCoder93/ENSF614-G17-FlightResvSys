package data.sqlite;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.sqlite.SQLiteDataSource;

/** Creates the shared SQLite data source with required per-connection settings. */
public final class SqliteDataSourceFactory {
  private SqliteDataSourceFactory() {}

  public static SQLiteDataSource create(DatabaseSettings settings) throws IOException {
    Objects.requireNonNull(settings, "settings");

    Path databaseFile = settings.databaseFile();
    Path parent = databaseFile.getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }

    SQLiteDataSource dataSource = new SQLiteDataSource();
    dataSource.setUrl("jdbc:sqlite:" + databaseFile);
    dataSource.setEnforceForeignKeys(true);
    dataSource.setBusyTimeout(2_000);
    return dataSource;
  }
}
