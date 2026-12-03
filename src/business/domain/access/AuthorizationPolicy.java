package business.domain.access;

import business.domain.account.UserRole;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Fixed, default-deny permissions for the roles in this application. */
public final class AuthorizationPolicy {
  private static final Set<Permission> CUSTOMER =
      Set.copyOf(
          EnumSet.of(
              Permission.VIEW_OWN_PROFILE,
              Permission.EDIT_OWN_PROFILE,
              Permission.SEARCH_FLIGHTS,
              Permission.VIEW_FLIGHT_DETAILS,
              Permission.CREATE_OWN_RESERVATION,
              Permission.CANCEL_OWN_RESERVATION,
              Permission.VIEW_OWN_RESERVATIONS,
              Permission.PAY_OWN_RESERVATION));
  private static final Set<Permission> STAFF =
      Set.copyOf(
          EnumSet.of(
              Permission.CREATE_CUSTOMER_ACCOUNT,
              Permission.LIST_CUSTOMERS,
              Permission.VIEW_CUSTOMER_PROFILE,
              Permission.EDIT_CUSTOMER_PROFILE,
              Permission.VIEW_CUSTOMER_RESERVATIONS,
              Permission.MODIFY_CUSTOMER_RESERVATION,
              Permission.VIEW_SCHEDULES));
  private static final Set<Permission> ADMIN =
      Set.copyOf(
          EnumSet.of(
              Permission.LIST_ACCOUNTS,
              Permission.PROMOTE_ACCOUNTS,
              Permission.MANAGE_FLIGHTS,
              Permission.MANAGE_ROUTES,
              Permission.MANAGE_AIRCRAFT,
              Permission.MANAGE_SCHEDULES));
  private static final Map<UserRole, Set<Permission>> PERMISSIONS =
      Map.of(
          UserRole.CUSTOMER,
          CUSTOMER,
          UserRole.FLIGHT_AGENT,
          combine(CUSTOMER, STAFF),
          UserRole.SYSTEM_ADMINISTRATOR,
          combine(CUSTOMER, STAFF, ADMIN));

  public boolean allows(UserRole role, Permission permission) {
    if (role == null || permission == null) {
      return false;
    }
    // Booking permissions are role-exclusive; other inherited Package A/B/D rules stay unchanged.
    return switch (permission) {
      case CREATE_OWN_RESERVATION, CANCEL_OWN_RESERVATION, VIEW_OWN_RESERVATIONS ->
          role == UserRole.CUSTOMER;
      case VIEW_CUSTOMER_RESERVATIONS, MODIFY_CUSTOMER_RESERVATION -> role == UserRole.FLIGHT_AGENT;
      default -> PERMISSIONS.get(role).contains(permission);
    };
  }

  public void require(AuthenticatedPrincipal principal, Permission permission) {
    if (principal == null || !allows(principal.role(), permission)) {
      throw forbidden();
    }
  }

  public void requireOwnerAndPermission(
      AuthenticatedPrincipal principal, long actualOwnerAccountId, Permission ownAction) {
    if (principal == null
        || actualOwnerAccountId <= 0
        || principal.accountId() != actualOwnerAccountId
        || !allows(principal.role(), ownAction)) {
      throw forbidden();
    }
  }

  private static Set<Permission> combine(Set<Permission> first, Set<Permission> second) {
    EnumSet<Permission> combined = EnumSet.noneOf(Permission.class);
    combined.addAll(first);
    combined.addAll(second);
    return Set.copyOf(combined);
  }

  private static Set<Permission> combine(
      Set<Permission> first, Set<Permission> second, Set<Permission> third) {
    EnumSet<Permission> combined = EnumSet.noneOf(Permission.class);
    combined.addAll(first);
    combined.addAll(second);
    combined.addAll(third);
    return Set.copyOf(combined);
  }

  private static AccessFailure forbidden() {
    return new AccessFailure(AccessFailure.Code.FORBIDDEN, null, "You are not allowed to do that.");
  }
}
