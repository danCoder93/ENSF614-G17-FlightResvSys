package business.interfaces.access;

/** Repositories sharing one operation-scoped persistence context. */
public interface AccessRepositoryScope {
  AccountRepository accounts();

  CustomerProfileRepository customers();

  StaffProfileRepository staff();
}
