package business.interfaces.persistence;

/** One application operation to run atomically with a feature-owned repository scope. */
@FunctionalInterface
public interface TransactionWork<S, T> {
  T execute(S repositories);
}
