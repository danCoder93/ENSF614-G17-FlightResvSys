package data.jpa.access;

import business.domain.access.AccessFailure;
import business.domain.account.StaffProfile;
import business.interfaces.access.StaffProfileRepository;
import data.jpa.entity.StaffProfileEntity;
import data.jpa.entity.UserAccountEntity;
import jakarta.persistence.EntityManager;
import java.util.Objects;
import java.util.Optional;

/** JPA shared-key staff profile operations. */
public final class JpaStaffProfileRepository implements StaffProfileRepository {
  private final EntityManager entityManager;

  public JpaStaffProfileRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public Optional<StaffProfile> findByAccountId(long accountId) {
    return Optional.ofNullable(entityManager.find(StaffProfileEntity.class, accountId))
        .map(AccessMapper::staffProfile);
  }

  @Override
  public StaffProfile insert(long accountId, String employeeNumber) {
    Objects.requireNonNull(employeeNumber, "employeeNumber");
    UserAccountEntity account = entityManager.find(UserAccountEntity.class, accountId);
    if (account == null) {
      throw new AccessFailure(
          AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE, null, "The account is unavailable.");
    }
    StaffProfileEntity profile = new StaffProfileEntity(account, employeeNumber);
    entityManager.persist(profile);
    entityManager.flush();
    return AccessMapper.staffProfile(profile);
  }
}
