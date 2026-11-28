package data.jpa.access;

import business.domain.access.AccessFailure;
import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import business.interfaces.access.CustomerProfileRepository;
import data.jpa.entity.CustomerProfileEntity;
import data.jpa.entity.UserAccountEntity;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** JPA customer profile operations; every call shares its scope's EntityManager. */
public final class JpaCustomerProfileRepository implements CustomerProfileRepository {
  private final EntityManager entityManager;

  public JpaCustomerProfileRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public Optional<CustomerProfile> findById(long customerId) {
    return Optional.ofNullable(entityManager.find(CustomerProfileEntity.class, customerId))
        .map(AccessMapper::customerProfile);
  }

  @Override
  public Optional<CustomerProfile> findByAccountId(long accountId) {
    return entityManager
        .createQuery(
            "select profile from CustomerProfileEntity profile "
                + "where profile.account.accountId = :accountId",
            CustomerProfileEntity.class)
        .setParameter("accountId", accountId)
        .getResultStream()
        .findFirst()
        .map(AccessMapper::customerProfile);
  }

  @Override
  public List<CustomerProfile> list() {
    return entityManager
        .createQuery(
            "select profile from CustomerProfileEntity profile order by profile.customerId",
            CustomerProfileEntity.class)
        .getResultList()
        .stream()
        .map(AccessMapper::customerProfile)
        .toList();
  }

  @Override
  public CustomerProfile insert(long accountId, PersonalDetails details, Instant now) {
    Objects.requireNonNull(details, "details");
    Objects.requireNonNull(now, "now");
    UserAccountEntity account = entityManager.find(UserAccountEntity.class, accountId);
    if (account == null) {
      throw new AccessFailure(
          AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE, null, "The account is unavailable.");
    }
    CustomerProfileEntity profile =
        new CustomerProfileEntity(details.firstName(), details.lastName(), now);
    profile.linkAccount(account);
    profile.setContactEmail(details.contactEmail());
    profile.setPhone(details.phone());
    entityManager.persist(profile);
    entityManager.flush();
    return AccessMapper.customerProfile(profile);
  }

  @Override
  public CustomerProfile update(long customerId, long expectedVersion, PersonalDetails details) {
    Objects.requireNonNull(details, "details");
    CustomerProfileEntity profile = entityManager.find(CustomerProfileEntity.class, customerId);
    if (profile == null) {
      throw new AccessFailure(
          AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
          null,
          "The customer profile is unavailable.");
    }
    if (profile.getVersion() == null || profile.getVersion() != expectedVersion) {
      throw new AccessFailure(
          AccessFailure.Code.STALE_EDIT, null, "The profile changed. Refresh and try again.");
    }
    profile.setFirstName(details.firstName());
    profile.setLastName(details.lastName());
    profile.setContactEmail(details.contactEmail());
    profile.setPhone(details.phone());
    entityManager.flush();
    return AccessMapper.customerProfile(profile);
  }
}
