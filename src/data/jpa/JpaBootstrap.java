package data.jpa;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Persistence;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import javax.sql.DataSource;

/** Builds the one application-lifetime JPA factory around the shared data source. */
public final class JpaBootstrap {
  private static final String PERSISTENCE_UNIT = "flight-reservation";

  private JpaBootstrap() {}

  public static EntityManagerFactory createEntityManagerFactory(DataSource dataSource) {
    Objects.requireNonNull(dataSource, "dataSource");

    Map<String, Object> properties = new HashMap<>();
    properties.put("jakarta.persistence.nonJtaDataSource", dataSource);
    properties.put("hibernate.dialect", "org.hibernate.community.dialect.SQLiteDialect");
    properties.put("hibernate.hbm2ddl.auto", "none");
    return Persistence.createEntityManagerFactory(PERSISTENCE_UNIT, properties);
  }
}
