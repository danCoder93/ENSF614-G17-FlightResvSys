package data.jpa.access;

import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.access.AccountRepository;
import business.interfaces.access.CustomerProfileRepository;
import business.interfaces.access.StaffProfileRepository;
import jakarta.persistence.EntityManager;
import java.util.Objects;

/** Builds all Package A repositories around the transaction's shared EntityManager. */
public final class JpaAccessRepositoryScope implements AccessRepositoryScope {
  private final AccountRepository accounts;
  private final CustomerProfileRepository customers;
  private final StaffProfileRepository staff;

  public JpaAccessRepositoryScope(EntityManager entityManager) {
    Objects.requireNonNull(entityManager, "entityManager");
    this.accounts = new JpaAccountRepository(entityManager);
    this.customers = new JpaCustomerProfileRepository(entityManager);
    this.staff = new JpaStaffProfileRepository(entityManager);
  }

  @Override
  public AccountRepository accounts() {
    return accounts;
  }

  @Override
  public CustomerProfileRepository customers() {
    return customers;
  }

  @Override
  public StaffProfileRepository staff() {
    return staff;
  }
}
