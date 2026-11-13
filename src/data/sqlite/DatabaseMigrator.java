package data.sqlite;

import java.util.Objects;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

/** Applies team-authored SQL migrations before persistence starts. */
public final class DatabaseMigrator {
  private static final String MIGRATION_LOCATION = "classpath:db/migration";

  private DatabaseMigrator() {}

  public static void migrate(DataSource dataSource) {
    Objects.requireNonNull(dataSource, "dataSource");

    Flyway.configure()
        .dataSource(dataSource)
        .locations(MIGRATION_LOCATION)
        .failOnMissingLocations(false)
        .load()
        .migrate();
  }
}
