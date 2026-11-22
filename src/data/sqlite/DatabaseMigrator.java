package data.sqlite;

import data.sqlite.migration.V3__require_profiles_and_add_staff;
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
        .javaMigrations(new V3__require_profiles_and_add_staff())
        .failOnMissingLocations(true)
        .load()
        .migrate();
  }
}
