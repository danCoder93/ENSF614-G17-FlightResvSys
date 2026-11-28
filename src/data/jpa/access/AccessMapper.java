package data.jpa.access;

import business.domain.access.AccessFailure;
import business.domain.account.StaffProfile;
import business.domain.account.UserAccount;
import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import data.jpa.entity.CustomerProfileEntity;
import data.jpa.entity.StaffProfileEntity;
import data.jpa.entity.UserAccountEntity;
import java.util.Objects;

/** Converts persistence entities into immutable business snapshots. */
public final class AccessMapper {
  private AccessMapper() {}

  public static UserAccount userAccount(UserAccountEntity entity) {
    Objects.requireNonNull(entity, "entity");
    return new UserAccount(
        requiredId(entity.getAccountId(), "accountId"),
        entity.getEmailNormalized(),
        entity.getRole(),
        entity.getAccountStatus(),
        entity.getCreatedAtUtc(),
        entity.getVersion() == null ? 0 : entity.getVersion());
  }

  public static CustomerProfile customerProfile(CustomerProfileEntity entity) {
    Objects.requireNonNull(entity, "entity");
    UserAccountEntity account = entity.getAccount();
    if (account == null) {
      throw new AccessFailure(
          AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
          null,
          "The customer profile is missing its account link.");
    }
    return new CustomerProfile(
        requiredId(entity.getCustomerId(), "customerId"),
        requiredId(account.getAccountId(), "accountId"),
        personalDetails(entity),
        entity.getProfileStatus(),
        entity.getCreatedAtUtc(),
        entity.getVersion() == null ? 0 : entity.getVersion());
  }

  public static StaffProfile staffProfile(StaffProfileEntity entity) {
    Objects.requireNonNull(entity, "entity");
    return new StaffProfile(
        requiredId(entity.getAccountId(), "accountId"), entity.getEmployeeNumber());
  }

  private static long requiredId(Long id, String field) {
    if (id == null || id <= 0) {
      throw new AccessFailure(
          AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
          field,
          "Stored account or profile data is unavailable.");
    }
    return id;
  }

  private static PersonalDetails personalDetails(CustomerProfileEntity entity) {
    try {
      return new PersonalDetails(
          entity.getFirstName(), entity.getLastName(), entity.getContactEmail(), entity.getPhone());
    } catch (AccessFailure failure) {
      if (failure.code() != AccessFailure.Code.VALIDATION) {
        throw failure;
      }
      throw new AccessFailure(
          AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
          failure.field(),
          "Stored customer profile data is unavailable.");
    }
  }
}
