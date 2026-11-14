package data.sqlite;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DatabaseSettingsTest {
  @Test
  void explicitPathOverridesThePerUserDefault(@TempDir Path home) {
    Path requestedPath = home.resolve("custom/flight-reservation.db");

    assertEquals(
        requestedPath.toAbsolutePath().normalize(),
        resolvedPath(Map.of("FLIGHT_RESV_DB_PATH", requestedPath.toString()), home));
  }

  @Test
  void blankOverrideFallsBackToThePerUserDefault(@TempDir Path home) {

    assertEquals(
        home.resolve(".flight-resv/flight-reservation.db"),
        resolvedPath(Map.of("FLIGHT_RESV_DB_PATH", "  "), home));
  }

  private static Path resolvedPath(Map<String, String> environment, Path userHome) {
    return DatabaseSettings.resolve(environment, userHome).databaseFile();
  }
}
