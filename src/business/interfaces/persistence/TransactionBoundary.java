package business.interfaces.persistence;

/** Runs one use-case operation inside one persistence transaction. */
public interface TransactionBoundary<S> {
  <T> T execute(TransactionWork<S, T> work);
}
