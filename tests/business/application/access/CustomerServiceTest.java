package business.application.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.AccountStatus;
import business.domain.account.UserRole;
import business.domain.customer.PersonalDetails;
import business.interfaces.access.CustomerIdentityLookup;
import org.junit.jupiter.api.Test;

class CustomerServiceTest {
  @Test
  void customerCanReadAndEditOnlyTheirOwnProfileAndResolveTheirOwnIdentity() {
    var store = new AccessServiceFixtures.Store();
    var owner =
        store.addAccount(
            "owner@example.test", "verifier-one", UserRole.CUSTOMER, AccountStatus.ACTIVE);
    var other =
        store.addAccount(
            "other@example.test", "verifier-two", UserRole.CUSTOMER, AccountStatus.ACTIVE);
    var ownerProfile = store.addCustomer(owner.accountId(), details("Owner", "owner@example.test"));
    var otherProfile = store.addCustomer(other.accountId(), details("Other", "other@example.test"));
    var session = authenticated(owner.accountId(), UserRole.CUSTOMER);
    var boundary = new AccessServiceFixtures.Boundary(store);
    CustomerService service = service(boundary, session);
    CustomerIdentityLookup identities = service;

    assertEquals(ownerProfile, service.getMyProfile());
    int callsBeforeIdentityLookup = boundary.calls;
    assertEquals(ownerProfile.customerId(), identities.customerIdForAccount(owner.accountId()));
    assertEquals(callsBeforeIdentityLookup + 1, boundary.calls);
    assertThrows(AccessFailure.class, service::listCustomers);
    assertThrows(AccessFailure.class, () -> service.getCustomer(otherProfile.customerId()));
    assertThrows(AccessFailure.class, () -> identities.customerIdForAccount(other.accountId()));
    assertThrows(
        AccessFailure.class,
        () ->
            service.updateProfile(
                otherProfile.customerId(), 0, details("Changed", "other@example.test")));

    var editedDetails =
        new PersonalDetails("Owner Updated", "Customer", "Contact@Example.Test", null);
    var updated = service.updateProfile(ownerProfile.customerId(), 0, editedDetails);
    assertEquals(editedDetails, updated.details());
    assertEquals(
        "owner@example.test",
        store.accounts().findById(owner.accountId()).orElseThrow().emailNormalized());
    assertEquals(
        UserRole.CUSTOMER, store.accounts().findById(owner.accountId()).orElseThrow().role());
  }

  @Test
  void myProfileViewProvidesReadOnlyLoginEmailAndLoginRoleStaffNumber() {
    var store = new AccessServiceFixtures.Store();
    var customer =
        store.addAccount(
            "customer@example.test", "verifier", UserRole.CUSTOMER, AccountStatus.ACTIVE);
    store.addCustomer(customer.accountId(), details("Customer", "customer@example.test"));
    var agent =
        store.addAccount(
            "agent@example.test", "agent-verifier", UserRole.FLIGHT_AGENT, AccountStatus.ACTIVE);
    store.addCustomer(agent.accountId(), details("Agent", "agent@example.test"));
    store.addStaff(agent.accountId(), "EMP-000002");

    var customerView =
        service(new AccessServiceFixtures.Boundary(store), authenticated(1, UserRole.CUSTOMER))
            .getMyProfileView();
    var agentView =
        service(new AccessServiceFixtures.Boundary(store), authenticated(2, UserRole.FLIGHT_AGENT))
            .getMyProfileView();

    assertEquals("customer@example.test", customerView.loginEmail());
    assertEquals(null, customerView.employeeNumber());
    assertEquals("agent@example.test", agentView.loginEmail());
    assertEquals("EMP-000002", agentView.employeeNumber());
  }

  @Test
  void agentsAndAdministratorsCanAssistWithCustomerProfilesAndIdentityLookup() {
    for (UserRole staffRole :
        new UserRole[] {UserRole.FLIGHT_AGENT, UserRole.SYSTEM_ADMINISTRATOR}) {
      var store = new AccessServiceFixtures.Store();
      var customer =
          store.addAccount(
              "customer@example.test", "verifier", UserRole.CUSTOMER, AccountStatus.ACTIVE);
      var profile =
          store.addCustomer(customer.accountId(), details("Customer", "customer@example.test"));
      var staff =
          store.addAccount("staff@example.test", "staff-verifier", staffRole, AccountStatus.ACTIVE);
      store.addCustomer(staff.accountId(), details("Staff", "staff@example.test"));
      store.addStaff(staff.accountId(), "EMP-000002");
      var service =
          service(
              new AccessServiceFixtures.Boundary(store),
              authenticated(staff.accountId(), staffRole));

      assertEquals(2, service.listCustomers().size());
      assertEquals(profile, service.getCustomer(profile.customerId()));
      assertEquals(profile.customerId(), service.customerIdForAccount(customer.accountId()));
      assertEquals(
          new PersonalDetails(
              "Customer Updated", "Person", "new-contact@example.test", "+1 403 555 0100"),
          service
              .updateProfile(
                  profile.customerId(),
                  profile.version(),
                  new PersonalDetails(
                      "Customer Updated", "Person", "new-contact@example.test", "+1 403 555 0100"))
              .details());
      assertEquals(
          "customer@example.test",
          store.accounts().findById(customer.accountId()).orElseThrow().emailNormalized());
      assertEquals(staffRole, store.accounts().findById(staff.accountId()).orElseThrow().role());
      assertEquals(
          "EMP-000002",
          store.staff().findByAccountId(staff.accountId()).orElseThrow().employeeNumber());
    }
  }

  @Test
  void staleEditDoesNotOverwriteTheMostRecentProfileDetails() {
    var store = new AccessServiceFixtures.Store();
    var account =
        store.addAccount("owner@example.test", "verifier", UserRole.CUSTOMER, AccountStatus.ACTIVE);
    var profile = store.addCustomer(account.accountId(), details("Owner", "owner@example.test"));
    var service =
        service(
            new AccessServiceFixtures.Boundary(store),
            authenticated(account.accountId(), UserRole.CUSTOMER));
    var firstEdit = new PersonalDetails("Newer", "Details", "new@example.test", null);
    service.updateProfile(profile.customerId(), profile.version(), firstEdit);

    AccessFailure stale =
        assertThrows(
            AccessFailure.class,
            () ->
                service.updateProfile(
                    profile.customerId(),
                    profile.version(),
                    new PersonalDetails("Older", "Details", "old@example.test", null)));

    assertEquals(AccessFailure.Code.STALE_EDIT, stale.code());
    assertEquals(firstEdit, service.getMyProfile().details());
  }

  @Test
  void loggedOutCallsIncludingIdentityLookupAreDeniedBeforePersistence() {
    var store = new AccessServiceFixtures.Store();
    var boundary = new AccessServiceFixtures.Boundary(store);
    var service = service(boundary, new SessionManager());

    assertThrows(AccessFailure.class, service::getMyProfile);
    assertThrows(AccessFailure.class, service::listCustomers);
    assertThrows(AccessFailure.class, () -> service.getCustomer(1));
    assertThrows(
        AccessFailure.class, () -> service.updateProfile(1, 0, details("No", "no@example.test")));
    assertThrows(AccessFailure.class, () -> service.customerIdForAccount(1));
    assertEquals(0, boundary.calls);
  }

  private static CustomerService service(
      AccessServiceFixtures.Boundary boundary, SessionManager session) {
    return new CustomerService(boundary, session, new AuthorizationPolicy());
  }

  private static SessionManager authenticated(long accountId, UserRole role) {
    var session = new SessionManager();
    long attempt = session.beginLoginAttempt();
    session.establishIfCurrent(attempt, new AuthenticatedPrincipal(accountId, role));
    return session;
  }

  private static PersonalDetails details(String firstName, String email) {
    return new PersonalDetails(firstName, "Customer", email, null);
  }
}
