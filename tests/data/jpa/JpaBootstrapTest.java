package data.jpa;

import static org.junit.jupiter.api.Assertions.assertTrue;

import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JpaBootstrapTest {
  @Test
  void createsAnApplicationScopedFactoryWithoutFeatureEntities(@TempDir Path tempDir)
      throws Exception {
    DatabaseSettings settings = new DatabaseSettings(tempDir.resolve("empty.db"));

    try (EntityManagerFactory factory =
        JpaBootstrap.createEntityManagerFactory(SqliteDataSourceFactory.create(settings))) {
      assertTrue(factory.isOpen());
    }
  }
}
