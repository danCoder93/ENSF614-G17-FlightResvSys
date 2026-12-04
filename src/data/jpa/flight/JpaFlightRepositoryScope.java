package data.jpa.flight;

import business.interfaces.flight.FlightAdminRepository;
import business.interfaces.flight.FlightQueryRepository;
import business.interfaces.flight.FlightRepositoryScope;
import jakarta.persistence.EntityManager;
import java.util.Objects;

/** Creates flight repositories that share one operation-scoped EntityManager. */
public final class JpaFlightRepositoryScope implements FlightRepositoryScope {
  private final FlightQueryRepository flights;
  private final FlightAdminRepository admin;

  public JpaFlightRepositoryScope(EntityManager entityManager) {
    Objects.requireNonNull(entityManager, "entityManager");
    flights = new JpaFlightQueryRepository(entityManager);
    admin = new JpaFlightAdminRepository(entityManager);
  }

  @Override
  public FlightQueryRepository flights() {
    return flights;
  }

  @Override
  public FlightAdminRepository admin() {
    return admin;
  }
}
