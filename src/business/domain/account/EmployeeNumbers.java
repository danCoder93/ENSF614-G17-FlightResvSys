package business.domain.account;

import business.domain.access.AccessFailure;

/** Creates the stable employee number assigned when an account first becomes staff. */
public final class EmployeeNumbers {
  private EmployeeNumbers() {}

  public static String forAccount(long accountId) {
    if (accountId <= 0) {
      throw new AccessFailure(
          AccessFailure.Code.VALIDATION, "accountId", "Account identifier must be positive.");
    }
    String digits = Long.toString(accountId);
    return "EMP-" + "0".repeat(Math.max(0, 6 - digits.length())) + digits;
  }
}
