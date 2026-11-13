package data.sqlite;

import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/** Resolves the local database file used by the desktop application. */
public record DatabaseSettings(Path databaseFile) {
  private static final String DATABASE_PATH_ENV = "FLIGHT_RESV_DB_PATH";
  private static final String DATABASE_DIRECTORY = ".flight-resv";
  private static final String DATABASE_FILENAME = "flight-reservation.db";

  public DatabaseSettings {
    databaseFile =
        Objects.requireNonNull(databaseFile, "databaseFile").toAbsolutePath().normalize();
  }

  public static DatabaseSettings fromEnvironment() {
    return resolve(System.getenv(), Path.of(System.getProperty("user.home")));
  }

  static DatabaseSettings resolve(Map<String, String> environment, Path userHome) {
    Objects.requireNonNull(environment, "environment");
    Objects.requireNonNull(userHome, "userHome");

    String configuredPath = environment.get(DATABASE_PATH_ENV);
    Path databaseFile =
        configuredPath == null || configuredPath.isBlank()
            ? userHome.resolve(DATABASE_DIRECTORY).resolve(DATABASE_FILENAME)
            : Path.of(configuredPath);

    return new DatabaseSettings(databaseFile);
  }
}
