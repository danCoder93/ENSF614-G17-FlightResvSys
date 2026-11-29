package data.jpa.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import business.domain.access.AccessFailure;
import business.domain.account.AccountStatus;
import business.domain.account.UserRole;
import business.domain.customer.PersonalDetails;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.persistence.PersistenceFailure;
import business.interfaces.persistence.PersistenceFailureKind;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.security.Pbkdf2PasswordService;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class AccessRepositoryTest {
  @Test
  void mapsAllSeededAccountsProfilesAndStaffWithoutLeakingVerifiers(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("seeded.db"))) {
      var accounts = fixture.boundary.execute(scope -> scope.accounts().list());
      assertEquals(10, accounts.size());
      assertEquals(UserRole.CUSTOMER, accounts.get(0).role());
      assertEquals(AccountStatus.ACTIVE, accounts.get(0).accountStatus());

      List<LoginFixture> loginFixtures =
          List.of(
              new LoginFixture(
                  "avery.morgan@flight-resv.test", "Demo-Customer-01-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "sam.rivera@flight-resv.test", "Demo-Customer-02-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "jordan.kim@flight-resv.test", "Demo-Customer-03-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "taylor.brooks@flight-resv.test", "Demo-Agent-2026!", UserRole.FLIGHT_AGENT),
              new LoginFixture(
                  "alex.chen@flight-resv.test", "Demo-Admin-2026!", UserRole.SYSTEM_ADMINISTRATOR),
              new LoginFixture(
                  "maya.patel@flight-resv.test", "Demo-Customer-04-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "luca.moretti@flight-resv.test", "Demo-Customer-05-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "nia.okafor@flight-resv.test", "Demo-Customer-06-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "sofia.chen@flight-resv.test", "Demo-Agent-02-2026!", UserRole.FLIGHT_AGENT),
              new LoginFixture(
                  "daniel.ibrahim@flight-resv.test",
                  "Demo-Admin-02-2026!",
                  UserRole.SYSTEM_ADMINISTRATOR));
      Pbkdf2PasswordService passwords = new Pbkdf2PasswordService();
      for (LoginFixture expected : loginFixtures) {
        var credential =
            fixture.boundary.execute(
                scope -> scope.accounts().findForAuthentication(expected.email()).orElseThrow());
        assertEquals(expected.role(), credential.role());
        assertTrue(
            passwords.verify(expected.password().toCharArray(), credential.encodedVerifier()));
        var ordinary =
            fixture.boundary.execute(
                scope -> scope.accounts().findById(credential.accountId()).orElseThrow());
        assertEquals(expected.email(), ordinary.emailNormalized());
        assertEquals(expected.role(), ordinary.role());
        assertFalse(ordinary.toString().contains(credential.encodedVerifier()));
      }

      assertEquals(10, fixture.boundary.execute(scope -> scope.customers().list()).size());
      var agent = fixture.boundary.execute(scope -> scope.staff().findByAccountId(4).orElseThrow());
      var admin = fixture.boundary.execute(scope -> scope.staff().findByAccountId(5).orElseThrow());
      assertEquals(4, agent.accountId());
      assertEquals("EMP-000004", agent.employeeNumber());
      assertEquals(5, admin.accountId());
      assertEquals("EMP-000005", admin.employeeNumber());
    }
  }

  @Test
  void insertsAndUpdatesProfilesWithVersionChecksAndBoundQueryValues(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("profile-write.db"))) {
      var created =
          fixture.boundary.execute(
              scope ->
                  scope
                      .accounts()
                      .insertCustomer(
                          "safe@example.test",
                          "encoded-test-verifier",
                          Instant.parse("2026-11-21T10:00:00Z")));
      var details =
          new PersonalDetails("O'Connor", "D'Angelo", "O'Connor@Example.Test", "+1 (403) 555-0100");
      var profile =
          fixture.boundary.execute(
              scope ->
                  scope
                      .customers()
                      .insert(created.accountId(), details, Instant.parse("2026-11-21T10:00:00Z")));
      assertEquals(details, profile.details());
      assertEquals(0, profile.version());

      var edited =
          fixture.boundary.execute(
              scope ->
                  scope
                      .customers()
                      .update(
                          profile.customerId(),
                          profile.version(),
                          new PersonalDetails(
                              "O'Connor; DROP TABLE user_account",
                              "D'Angelo",
                              "contact@example.test",
                              null)));
      assertEquals(profile.version() + 1, edited.version());
      assertEquals("O'Connor; DROP TABLE user_account", edited.details().firstName());
      assertEquals(
          "safe@example.test",
          fixture
              .boundary
              .execute(scope -> scope.accounts().findById(created.accountId()).orElseThrow())
              .emailNormalized());
      assertThrows(
          AccessFailure.class,
          () ->
              fixture.boundary.execute(
                  scope ->
                      scope.customers().update(profile.customerId(), profile.version(), details)));
      boolean injectionReturnedNoRows =
          fixture.boundary.execute(
              scope -> scope.accounts().findForAuthentication("x' OR 1=1 --").isEmpty());
      assertTrue(injectionReturnedNoRows);
    }
  }

  @Test
  void duplicateEmailIsClassifiedNarrowlyAndOtherConstraintFailuresRemainPersistenceFailures(
      @TempDir Path dir) throws Exception {
    try (Fixture fixture = fixture(dir.resolve("constraints.db"))) {
      String seedVerifier =
          fixture.boundary.execute(
              scope ->
                  scope
                      .accounts()
                      .findForAuthentication("avery.morgan@flight-resv.test")
                      .orElseThrow()
                      .encodedVerifier());
      AccessFailure duplicate =
          assertThrows(
              AccessFailure.class,
              () ->
                  fixture.boundary.execute(
                      scope ->
                          scope
                              .accounts()
                              .insertCustomer(
                                  "avery.morgan@flight-resv.test",
                                  seedVerifier,
                                  Instant.parse("2026-11-21T10:00:00Z"))));
      assertEquals(AccessFailure.Code.DUPLICATE_EMAIL, duplicate.code());

      try (Connection connection = fixture.dataSource.getConnection();
          Statement statement = connection.createStatement()) {
        statement.execute(
            "CREATE TRIGGER reject_new_accounts BEFORE INSERT ON user_account "
                + "BEGIN SELECT RAISE(ABORT, 'unrelated constraint'); END");
      }
      PersistenceFailure unrelated =
          assertThrows(
              PersistenceFailure.class,
              () ->
                  fixture.boundary.execute(
                      scope ->
                          scope
                              .accounts()
                              .insertCustomer(
                                  "unique@example.test",
                                  "encoded",
                                  Instant.parse("2026-11-21T10:00:00Z"))));
      assertEquals(PersistenceFailureKind.CONSTRAINT_VIOLATION, unrelated.getKind());
    }
  }

  @Test
  void transactionRollbackRemovesBothAccountAndCustomerProfile(@TempDir Path dir) throws Exception {
    try (Fixture fixture = fixture(dir.resolve("rollback.db"))) {
      int beforeAccounts = fixture.boundary.execute(scope -> scope.accounts().list().size());
      int beforeProfiles = fixture.boundary.execute(scope -> scope.customers().list().size());

      assertThrows(
          IllegalStateException.class,
          () ->
              fixture.boundary.execute(
                  scope -> {
                    var account =
                        scope
                            .accounts()
                            .insertCustomer(
                                "rollback@example.test",
                                "encoded",
                                Instant.parse("2026-11-21T10:00:00Z"));
                    scope
                        .customers()
                        .insert(
                            account.accountId(),
                            new PersonalDetails("Rollback", "Test", "rollback@example.test", null),
                            Instant.parse("2026-11-21T10:00:00Z"));
                    throw new IllegalStateException("force rollback");
                  }));

      int afterAccounts = fixture.boundary.execute(scope -> scope.accounts().list().size());
      int afterProfiles = fixture.boundary.execute(scope -> scope.customers().list().size());
      assertEquals(beforeAccounts, afterAccounts);
      assertEquals(beforeProfiles, afterProfiles);
    }
  }

  private static Fixture fixture(Path databasePath) throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(databasePath));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    return new Fixture(
        dataSource, factory, new JpaTransactionBoundary<>(factory, JpaAccessRepositoryScope::new));
  }

  private record LoginFixture(String email, String password, UserRole role) {}

  private static final class Fixture implements AutoCloseable {
    private final SQLiteDataSource dataSource;
    private final EntityManagerFactory factory;
    private final JpaTransactionBoundary<AccessRepositoryScope> boundary;

    private Fixture(
        SQLiteDataSource dataSource,
        EntityManagerFactory factory,
        JpaTransactionBoundary<AccessRepositoryScope> boundary) {
      this.dataSource = dataSource;
      this.factory = factory;
      this.boundary = boundary;
    }

    @Override
    public void close() {
      factory.close();
    }
  }
}
