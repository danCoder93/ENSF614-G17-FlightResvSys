package business.application.access;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.access.Permission;
import business.domain.account.EmployeeNumbers;
import business.domain.account.StaffProfile;
import business.domain.account.UserAccount;
import business.domain.account.UserRole;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.access.CurrentSession;
import business.interfaces.persistence.TransactionBoundary;
import java.util.List;
import java.util.Objects;

/** Administrator-only account listing and explicit upward role transitions. */
public final class RoleManagementService {
  private final TransactionBoundary<AccessRepositoryScope> transactions;
  private final CurrentSession currentSession;
  private final AuthorizationPolicy authorization;

  public RoleManagementService(
      TransactionBoundary<AccessRepositoryScope> transactions,
      CurrentSession currentSession,
      AuthorizationPolicy authorization) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.currentSession = Objects.requireNonNull(currentSession, "currentSession");
    this.authorization = Objects.requireNonNull(authorization, "authorization");
  }

  public List<UserAccount> listAccounts() {
    AuthenticatedPrincipal actor = currentSession.requirePrincipal();
    authorization.require(actor, Permission.LIST_ACCOUNTS);
    return transactions.execute(scope -> scope.accounts().list());
  }

  public UserAccount promote(long accountId, long expectedVersion, UserRole targetRole) {
    AuthenticatedPrincipal actor = currentSession.requirePrincipal();
    authorization.require(actor, Permission.PROMOTE_ACCOUNTS);
    if (targetRole == null) {
      throw validation("Choose a valid higher role.");
    }

    return transactions.execute(
        scope -> {
          UserAccount target =
              scope
                  .accounts()
                  .findById(accountId)
                  .orElseThrow(RoleManagementService::accountUnavailable);
          if (target.version() != expectedVersion) {
            throw new AccessFailure(
                AccessFailure.Code.STALE_EDIT, null, "The account changed. Refresh and try again.");
          }

          if (!target.role().promotionTargets().contains(targetRole)) {
            throw validation("That role change is not available.");
          }

          boolean firstStaffRole =
              target.role() == UserRole.CUSTOMER && targetRole != UserRole.CUSTOMER;
          boolean agentToAdministrator =
              target.role() == UserRole.FLIGHT_AGENT && targetRole == UserRole.SYSTEM_ADMINISTRATOR;

          scope
              .customers()
              .findByAccountId(accountId)
              .orElseThrow(RoleManagementService::accountUnavailable);
          StaffProfile existingStaff = scope.staff().findByAccountId(accountId).orElse(null);
          if (firstStaffRole && existingStaff != null) {
            throw accountUnavailable();
          }
          if (agentToAdministrator && existingStaff == null) {
            throw accountUnavailable();
          }

          UserAccount promoted = scope.accounts().promote(accountId, expectedVersion, targetRole);
          if (firstStaffRole) {
            scope.staff().insert(accountId, EmployeeNumbers.forAccount(accountId));
          }
          return promoted;
        });
  }

  private static AccessFailure validation(String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, "role", message);
  }

  private static AccessFailure accountUnavailable() {
    return new AccessFailure(
        AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE,
        null,
        "The account data required for this role change is unavailable.");
  }
}
