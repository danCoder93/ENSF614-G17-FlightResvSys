package business.domain.account;

import java.util.Objects;

/** Staff identity shared by flight agents and administrators. */
public record StaffProfile(long accountId, String employeeNumber) {
  public StaffProfile {
    if (accountId <= 0) {
      throw new IllegalArgumentException("accountId must be positive");
    }
    Objects.requireNonNull(employeeNumber, "employeeNumber");
    if (employeeNumber.isBlank()) {
      throw new IllegalArgumentException("employeeNumber must not be blank");
    }
  }
}
