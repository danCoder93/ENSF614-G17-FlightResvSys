package data.jpa;

import business.interfaces.persistence.PersistenceFailure;
import business.interfaces.persistence.PersistenceFailureKind;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceException;
import java.sql.SQLException;
import java.util.Objects;
import java.util.function.Function;
import org.hibernate.HibernateException;

/** Adapts a feature-owned repository scope to one resource-local JPA transaction. */
public final class JpaTransactionBoundary<S> implements TransactionBoundary<S> {
  private final EntityManagerFactory entityManagerFactory;
  private final Function<EntityManager, S> repositoryScopeFactory;

  public JpaTransactionBoundary(
      EntityManagerFactory entityManagerFactory,
      Function<EntityManager, S> repositoryScopeFactory) {
    this.entityManagerFactory =
        Objects.requireNonNull(entityManagerFactory, "entityManagerFactory");
    this.repositoryScopeFactory =
        Objects.requireNonNull(repositoryScopeFactory, "repositoryScopeFactory");
  }

  @Override
  public <T> T execute(TransactionWork<S, T> work) {
    Objects.requireNonNull(work, "work");
    try {
      return entityManagerFactory.callInTransaction(
          entityManager -> {
            S repositories =
                Objects.requireNonNull(
                    repositoryScopeFactory.apply(entityManager), "repository scope");
            return work.execute(repositories);
          });
    } catch (RuntimeException exception) {
      if (exception instanceof PersistenceFailure persistenceFailure) {
        throw persistenceFailure;
      }
      if (!isPersistenceFailure(exception)) {
        throw exception;
      }
      throw new PersistenceFailure(classify(exception), exception);
    }
  }

  private static boolean isPersistenceFailure(Throwable failure) {
    for (Throwable current = failure; current != null; current = current.getCause()) {
      if (current instanceof PersistenceException
          || current instanceof HibernateException
          || current instanceof SQLException) {
        return true;
      }
    }
    return false;
  }

  private static PersistenceFailureKind classify(Throwable failure) {
    for (Throwable current = failure; current != null; current = current.getCause()) {
      if (current instanceof OptimisticLockException) {
        return PersistenceFailureKind.OPTIMISTIC_CONFLICT;
      }
      if (current instanceof SQLException sqlException) {
        for (SQLException sql = sqlException; sql != null; sql = sql.getNextException()) {
          int primaryCode = sql.getErrorCode() & 0xff;
          if (primaryCode == 5 || primaryCode == 6) {
            return PersistenceFailureKind.RESOURCE_BUSY;
          }
          if (primaryCode == 19) {
            return PersistenceFailureKind.CONSTRAINT_VIOLATION;
          }
          if (primaryCode == 8
              || primaryCode == 10
              || primaryCode == 11
              || primaryCode == 13
              || primaryCode == 14
              || primaryCode == 26) {
            return PersistenceFailureKind.DATABASE_UNAVAILABLE;
          }
        }
      }
    }
    return PersistenceFailureKind.PERSISTENCE_FAILURE;
  }
}
