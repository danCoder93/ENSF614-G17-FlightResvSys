package business.domain.customer;

import java.time.Instant;
import java.util.Objects;

/** Immutable customer profile snapshot linked directly to its account. */
public record CustomerProfile(
    long customerId,
    long accountId,
    PersonalDetails details,
    ProfileStatus profileStatus,
    Instant createdAt,
    long version) {
  public CustomerProfile {
    if (customerId <= 0 || accountId <= 0) {
      throw new IllegalArgumentException("profile and account identifiers must be positive");
    }
    Objects.requireNonNull(details, "details");
    Objects.requireNonNull(profileStatus, "profileStatus");
    Objects.requireNonNull(createdAt, "createdAt");
    if (version < 0) {
      throw new IllegalArgumentException("version must not be negative");
    }
  }
}
