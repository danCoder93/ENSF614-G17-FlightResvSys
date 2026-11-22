package business.application.access;

import business.domain.access.AccessFailure;
import business.domain.account.AccountStatus;
import business.domain.account.StaffProfile;
import business.domain.account.UserAccount;
import business.domain.account.UserRole;
import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import business.domain.customer.ProfileStatus;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.access.AccountRepository;
import business.interfaces.access.CustomerProfileRepository;
import business.interfaces.access.StaffProfileRepository;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.persistence.TransactionWork;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class AccessServiceFixtures {
  private AccessServiceFixtures() {}

  static final class Store implements AccessRepositoryScope {
    private final Map<String, AccountRepository.LoginCredential> credentials =
        new LinkedHashMap<>();
    private final Map<Long, UserAccount> accounts = new LinkedHashMap<>();
    private final Map<Long, CustomerProfile> customers = new LinkedHashMap<>();
    private final Map<Long, StaffProfile> staff = new LinkedHashMap<>();
    private final AccountRepository accountRepository = new Accounts();
    private final CustomerProfileRepository customerRepository = new Customers();
    private final StaffProfileRepository staffRepository = new Staff();
    private long nextAccountId = 1;
    private long nextCustomerId = 1;
    boolean failProfileInsert;

    UserAccount addAccount(String email, String verifier, UserRole role, AccountStatus status) {
      long id = nextAccountId++;
      UserAccount account =
          new UserAccount(id, email, role, status, Instant.parse("2026-11-21T10:00:00Z"), 0);
      accounts.put(id, account);
      credentials.put(email, new AccountRepository.LoginCredential(id, role, status, verifier));
      return account;
    }

    CustomerProfile addCustomer(long accountId, PersonalDetails details) {
      CustomerProfile profile =
          new CustomerProfile(
              nextCustomerId++,
              accountId,
              details,
              ProfileStatus.ACTIVE,
              Instant.parse("2026-11-21T10:00:00Z"),
              0);
      customers.put(profile.customerId(), profile);
      return profile;
    }

    void addStaff(long accountId, String number) {
      staff.put(accountId, new StaffProfile(accountId, number));
    }

    int accountCount() {
      return accounts.size();
    }

    int customerCount() {
      return customers.size();
    }

    @Override
    public AccountRepository accounts() {
      return accountRepository;
    }

    @Override
    public CustomerProfileRepository customers() {
      return customerRepository;
    }

    @Override
    public StaffProfileRepository staff() {
      return staffRepository;
    }

    private final class Accounts implements AccountRepository {
      @Override
      public Optional<LoginCredential> findForAuthentication(String normalizedEmail) {
        return Optional.ofNullable(credentials.get(normalizedEmail));
      }

      @Override
      public Optional<UserAccount> findById(long accountId) {
        return Optional.ofNullable(accounts.get(accountId));
      }

      @Override
      public List<UserAccount> list() {
        return List.copyOf(accounts.values());
      }

      @Override
      public UserAccount insertCustomer(String email, String verifier, Instant now) {
        if (credentials.containsKey(email)) {
          throw new AccessFailure(
              AccessFailure.Code.DUPLICATE_EMAIL,
              "email",
              "An account with this email already exists.");
        }
        long id = nextAccountId++;
        UserAccount account =
            new UserAccount(id, email, UserRole.CUSTOMER, AccountStatus.ACTIVE, now, 0);
        accounts.put(id, account);
        credentials.put(
            email, new LoginCredential(id, UserRole.CUSTOMER, AccountStatus.ACTIVE, verifier));
        return account;
      }

      @Override
      public UserAccount promote(long accountId, long expectedVersion, UserRole targetRole) {
        UserAccount account = accounts.get(accountId);
        if (account == null || account.version() != expectedVersion) {
          throw new AccessFailure(AccessFailure.Code.STALE_EDIT, null, "The account changed.");
        }
        UserAccount promoted =
            new UserAccount(
                account.accountId(),
                account.emailNormalized(),
                targetRole,
                account.accountStatus(),
                account.createdAt(),
                account.version() + 1);
        accounts.put(accountId, promoted);
        LoginCredential old = credentials.get(account.emailNormalized());
        credentials.put(
            account.emailNormalized(),
            new LoginCredential(
                old.accountId(), targetRole, old.accountStatus(), old.encodedVerifier()));
        return promoted;
      }
    }

    private final class Customers implements CustomerProfileRepository {
      @Override
      public Optional<CustomerProfile> findById(long customerId) {
        return Optional.ofNullable(customers.get(customerId));
      }

      @Override
      public Optional<CustomerProfile> findByAccountId(long accountId) {
        return customers.values().stream()
            .filter(profile -> profile.accountId() == accountId)
            .findFirst();
      }

      @Override
      public List<CustomerProfile> list() {
        return List.copyOf(customers.values());
      }

      @Override
      public CustomerProfile insert(long accountId, PersonalDetails details, Instant now) {
        if (failProfileInsert) {
          throw new IllegalStateException("forced profile insert failure");
        }
        if (!accounts.containsKey(accountId)
            || customers.values().stream().anyMatch(profile -> profile.accountId() == accountId)) {
          throw new IllegalStateException("account/profile link is invalid");
        }
        return addCustomer(accountId, details);
      }

      @Override
      public CustomerProfile update(
          long customerId, long expectedVersion, PersonalDetails details) {
        CustomerProfile current = customers.get(customerId);
        if (current == null || current.version() != expectedVersion) {
          throw new AccessFailure(AccessFailure.Code.STALE_EDIT, null, "The profile changed.");
        }
        CustomerProfile updated =
            new CustomerProfile(
                current.customerId(),
                current.accountId(),
                details,
                current.profileStatus(),
                current.createdAt(),
                current.version() + 1);
        customers.put(customerId, updated);
        return updated;
      }
    }

    private final class Staff implements StaffProfileRepository {
      @Override
      public Optional<StaffProfile> findByAccountId(long accountId) {
        return Optional.ofNullable(staff.get(accountId));
      }

      @Override
      public StaffProfile insert(long accountId, String employeeNumber) {
        if (!accounts.containsKey(accountId) || staff.containsKey(accountId)) {
          throw new IllegalStateException("staff account is invalid");
        }
        StaffProfile result = new StaffProfile(accountId, employeeNumber);
        staff.put(accountId, result);
        return result;
      }
    }
  }

  static final class Boundary implements TransactionBoundary<AccessRepositoryScope> {
    private final Store store;
    boolean active;
    int calls;

    Boundary(Store store) {
      this.store = store;
    }

    @Override
    public <T> T execute(TransactionWork<AccessRepositoryScope, T> work) {
      if (active) {
        throw new IllegalStateException("nested transaction");
      }
      active = true;
      calls++;
      try {
        return work.execute(store);
      } finally {
        active = false;
      }
    }
  }

  static final class Passwords implements business.interfaces.access.PasswordService {
    private final Boundary boundary;
    String expectedPassword = "correct horse battery staple";
    int encodeCalls;
    int verifyCalls;
    int dummyCalls;
    boolean verifyResult = true;
    RuntimeException verifyFailure;
    Runnable duringVerify;
    final List<String> encodedInputs = new ArrayList<>();

    Passwords(Boundary boundary) {
      this.boundary = boundary;
    }

    @Override
    public String encode(char[] password) {
      if (boundary.active) {
        throw new AssertionError("password encoding ran inside the transaction");
      }
      encodeCalls++;
      encodedInputs.add(new String(password));
      return "fake-verifier-" + encodeCalls;
    }

    @Override
    public boolean verify(char[] password, String encodedVerifier) {
      if (boundary.active) {
        throw new AssertionError("password verification ran inside the transaction");
      }
      verifyCalls++;
      if (duringVerify != null) {
        duringVerify.run();
      }
      if (verifyFailure != null) {
        throw verifyFailure;
      }
      return verifyResult && expectedPassword.contentEquals(new String(password));
    }

    @Override
    public void performDummyVerification(char[] password) {
      if (boundary.active) {
        throw new AssertionError("dummy verification ran inside the transaction");
      }
      dummyCalls++;
    }
  }
}
