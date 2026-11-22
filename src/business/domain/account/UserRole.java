package business.domain.account;

import java.util.List;

public enum UserRole {
  CUSTOMER,
  FLIGHT_AGENT,
  SYSTEM_ADMINISTRATOR;

  /** Roles this role may be explicitly promoted to under the current account policy. */
  public List<UserRole> promotionTargets() {
    return switch (this) {
      case CUSTOMER -> List.of(FLIGHT_AGENT, SYSTEM_ADMINISTRATOR);
      case FLIGHT_AGENT -> List.of(SYSTEM_ADMINISTRATOR);
      case SYSTEM_ADMINISTRATOR -> List.of();
    };
  }
}
