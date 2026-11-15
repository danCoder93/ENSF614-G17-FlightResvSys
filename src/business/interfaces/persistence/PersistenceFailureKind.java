package business.interfaces.persistence;

/** Framework-independent categories for persistence failures visible to application operations. */
public enum PersistenceFailureKind {
  RESOURCE_BUSY,
  OPTIMISTIC_CONFLICT,
  CONSTRAINT_VIOLATION,
  DATABASE_UNAVAILABLE,
  PERSISTENCE_FAILURE
}
