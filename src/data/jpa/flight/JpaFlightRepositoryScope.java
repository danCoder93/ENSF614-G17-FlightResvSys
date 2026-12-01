package data.jpa.flight;

import business.interfaces.flight.FlightQueryRepository;
import business.interfaces.flight.FlightRepositoryScope;
import jakarta.persistence.EntityManager;
import java.util.Objects;

/** Creates flight repositories that share one operation-scoped EntityManager. */
public final class JpaFlightRepositoryScope implements FlightRepositoryScope {
  private final FlightQueryRepository flights;

  public JpaFlightRepositoryScope(EntityManager entityManager) {
    Objects.requireNonNull(entityManager, "entityManager");
    flights = new JpaFlightQueryRepository(entityManager);
  }

  @Override
  public FlightQueryRepository flights() {
    return flights;
  }
}
