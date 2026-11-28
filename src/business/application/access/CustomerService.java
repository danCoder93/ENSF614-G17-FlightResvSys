package business.application.access;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.access.Permission;
import business.domain.account.StaffProfile;
import business.domain.account.UserRole;
import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.access.CurrentSession;
import business.interfaces.access.CustomerIdentityLookup;
import business.interfaces.persistence.TransactionBoundary;
import java.util.List;
import java.util.Objects;

/** Applies owner-or-staff authorization to customer profile reads, edits, and identity lookup. */
public final class CustomerService implements CustomerIdentityLookup {
  private final TransactionBoundary<AccessRepositoryScope> transactions;
  private final CurrentSession currentSession;
  private final AuthorizationPolicy authorization;

  public CustomerService(
      TransactionBoundary<AccessRepositoryScope> transactions,
      CurrentSession currentSession,
      AuthorizationPolicy authorization) {
    this.transactions = Objects.requireNonNull(transactions, "transactions");
    this.currentSession = Objects.requireNonNull(currentSession, "currentSession");
    this.authorization = Objects.requireNonNull(authorization, "authorization");
  }

  public CustomerProfile getMyProfile() {
    AuthenticatedPrincipal actor = currentSession.requirePrincipal();
    authorization.require(actor, Permission.VIEW_OWN_PROFILE);
    return transactions.execute(scope -> myProfile(scope, actor.accountId()));
  }

  public MyProfileView getMyProfileView() {
    AuthenticatedPrincipal actor = currentSession.requirePrincipal();
    authorization.require(actor, Permission.VIEW_OWN_PROFILE);
    return transactions.execute(
        scope -> {
          CustomerProfile profile = myProfile(scope, actor.accountId());
          var account =
              scope
                  .accounts()
                  .findById(actor.accountId())
                  .orElseThrow(CustomerService::profileUnavailable);
          String employeeNumber = null;
          if (actor.role() == UserRole.FLIGHT_AGENT
              || actor.role() == UserRole.SYSTEM_ADMINISTRATOR) {
            StaffProfile staff =
                scope
                    .staff()
                    .findByAccountId(actor.accountId())
                    .orElseThrow(CustomerService::profileUnavailable);
            employeeNumber = staff.employeeNumber();
          }
          return new MyProfileView(profile, account.emailNormalized(), employeeNumber);
        });
  }

  public List<CustomerProfile> listCustomers() {
    AuthenticatedPrincipal actor = currentSession.requirePrincipal();
    authorization.require(actor, Permission.LIST_CUSTOMERS);
    return transactions.execute(scope -> scope.customers().list());
  }

  public CustomerProfile getCustomer(long customerId) {
    AuthenticatedPrincipal actor = currentSession.requirePrincipal();
    return transactions.execute(
        scope -> {
          CustomerProfile profile =
              scope
                  .customers()
                  .findById(customerId)
                  .orElseThrow(CustomerService::profileUnavailable);
          requireProfileView(actor, profile);
          return profile;
        });
  }

  public CustomerProfile updateProfile(
      long customerId, long expectedVersion, PersonalDetails details) {
    AuthenticatedPrincipal actor = currentSession.requirePrincipal();
    Objects.requireNonNull(details, "details");
    return transactions.execute(
        scope -> {
          CustomerProfile profile =
              scope
                  .customers()
                  .findById(customerId)
                  .orElseThrow(CustomerService::profileUnavailable);
          requireProfileEdit(actor, profile);
          if (profile.version() != expectedVersion) {
            throw new AccessFailure(
                AccessFailure.Code.STALE_EDIT,
                null,
                "The customer profile changed. Refresh and try again.");
          }
          return scope.customers().update(customerId, expectedVersion, details);
        });
  }

  @Override
  public long customerIdForAccount(long accountId) {
    AuthenticatedPrincipal actor = currentSession.requirePrincipal();
    return transactions.execute(
        scope -> {
          CustomerProfile profile =
              scope
                  .customers()
                  .findByAccountId(accountId)
                  .orElseThrow(CustomerService::profileUnavailable);
          requireProfileView(actor, profile);
          return profile.customerId();
        });
  }

  private void requireProfileView(AuthenticatedPrincipal actor, CustomerProfile profile) {
    if (actor.accountId() == profile.accountId()) {
      authorization.requireOwnerAndPermission(
          actor, profile.accountId(), Permission.VIEW_OWN_PROFILE);
    } else {
      authorization.require(actor, Permission.VIEW_CUSTOMER_PROFILE);
    }
  }

  private static CustomerProfile myProfile(AccessRepositoryScope scope, long accountId) {
    return scope
        .customers()
        .findByAccountId(accountId)
        .orElseThrow(CustomerService::profileUnavailable);
  }

  private void requireProfileEdit(AuthenticatedPrincipal actor, CustomerProfile profile) {
    if (actor.accountId() == profile.accountId()) {
      authorization.requireOwnerAndPermission(
          actor, profile.accountId(), Permission.EDIT_OWN_PROFILE);
    } else {
      authorization.require(actor, Permission.EDIT_CUSTOMER_PROFILE);
    }
  }

  private static AccessFailure profileUnavailable() {
    return new AccessFailure(
        AccessFailure.Code.ACCOUNT_DATA_UNAVAILABLE, null, "The customer profile is unavailable.");
  }

  public record MyProfileView(
      CustomerProfile customerProfile, String loginEmail, String employeeNumber) {
    public MyProfileView {
      Objects.requireNonNull(customerProfile, "customerProfile");
      Objects.requireNonNull(loginEmail, "loginEmail");
    }
  }
}
