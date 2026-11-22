package data.jpa.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.application.access.AuthenticationService;
import business.application.access.RegistrationService;
import business.application.access.SessionManager;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.EmployeeNumbers;
import business.domain.account.UserRole;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.persistence.PersistenceFailure;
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
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class AuthenticationFlowTest {
  @Test
  void signupLoginDuplicateAndProfileFailureAreAtomic(@TempDir Path dir) throws Exception {
    try (Fixture fixture = fixture(dir.resolve("registration-flow.db"))) {
      var session = new SessionManager();
      var passwords = new Pbkdf2PasswordService();
      var registration =
          new RegistrationService(
              fixture.transactions,
              passwords,
              session,
              new AuthorizationPolicy(),
              Clock.fixed(Instant.parse("2026-11-21T10:00:00Z"), ZoneOffset.UTC));
      var authentication = new AuthenticationService(fixture.transactions, passwords, session);
      String secret = "correct horse battery staple";

      RegistrationService.Receipt receipt;
      try (var command =
          new RegistrationService.Command(
              "Casey",
              "Customer",
              "  Casey@Example.Test ",
              secret.toCharArray(),
              secret.toCharArray(),
              null)) {
        receipt = registration.register(command);
      }
      int accountCount = fixture.transactions.execute(scope -> scope.accounts().list().size());
      int profileCount = fixture.transactions.execute(scope -> scope.customers().list().size());
      assertEquals(6, accountCount);
      assertEquals(6, profileCount);
      assertEquals("casey@example.test", receipt.emailNormalized());

      try (var command =
          new RegistrationService.Command(
              "Different",
              "Name",
              "casey@example.test",
              secret.toCharArray(),
              secret.toCharArray(),
              null)) {
        AccessFailure duplicate =
            assertThrows(AccessFailure.class, () -> registration.register(command));
        assertEquals(AccessFailure.Code.DUPLICATE_EMAIL, duplicate.code());
      }

      try (Connection connection = fixture.dataSource.getConnection();
          Statement statement = connection.createStatement()) {
        statement.execute(
            "CREATE TRIGGER fail_requested_profile BEFORE INSERT ON customer_profile "
                + "WHEN NEW.contact_email='rollback@example.test' "
                + "BEGIN SELECT RAISE(ABORT, 'forced test profile failure'); END");
      }
      try (var command =
          new RegistrationService.Command(
              "Rollback",
              "Person",
              "rollback@example.test",
              secret.toCharArray(),
              secret.toCharArray(),
              null)) {
        assertThrows(PersistenceFailure.class, () -> registration.register(command));
      }
      int accountsAfterFailure =
          fixture.transactions.execute(scope -> scope.accounts().list().size());
      int profilesAfterFailure =
          fixture.transactions.execute(scope -> scope.customers().list().size());
      assertEquals(accountCount, accountsAfterFailure);
      assertEquals(profileCount, profilesAfterFailure);

      long attempt = authentication.beginLoginAttempt();
      AuthenticatedPrincipal principal =
          authentication.login(attempt, receipt.emailNormalized(), secret.toCharArray());
      assertEquals(new AuthenticatedPrincipal(receipt.accountId(), UserRole.CUSTOMER), principal);
      assertEquals(principal, session.requirePrincipal());
    }
  }

  @Test
  void allSeededPersonasAuthenticateAndPromotedRoleTakesEffectOnNextLogin(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("persona-flow.db"))) {
      var passwords = new Pbkdf2PasswordService();
      var session = new SessionManager();
      var authentication = new AuthenticationService(fixture.transactions, passwords, session);
      List<LoginFixture> personas =
          List.of(
              new LoginFixture(
                  "demo.customer01@flight-resv.test", "Demo-Customer-01-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "demo.customer02@flight-resv.test", "Demo-Customer-02-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "demo.customer03@flight-resv.test", "Demo-Customer-03-2026!", UserRole.CUSTOMER),
              new LoginFixture(
                  "demo.agent@flight-resv.test", "Demo-Agent-2026!", UserRole.FLIGHT_AGENT),
              new LoginFixture(
                  "demo.admin@flight-resv.test",
                  "Demo-Admin-2026!",
                  UserRole.SYSTEM_ADMINISTRATOR));

      for (int i = 0; i < personas.size(); i++) {
        LoginFixture persona = personas.get(i);
        long attempt = authentication.beginLoginAttempt();
        assertEquals(
            new AuthenticatedPrincipal(i + 1, persona.role()),
            authentication.login(attempt, persona.email(), persona.password().toCharArray()));
        authentication.logout();
      }

      long customerLogin = authentication.beginLoginAttempt();
      AuthenticatedPrincipal customerPrincipal =
          authentication.login(
              customerLogin, personas.get(0).email(), personas.get(0).password().toCharArray());
      assertEquals(UserRole.CUSTOMER, customerPrincipal.role());

      fixture.transactions.execute(
          scope -> {
            scope.accounts().promote(1, 0, UserRole.FLIGHT_AGENT);
            scope.staff().insert(1, EmployeeNumbers.forAccount(1));
            return null;
          });
      assertEquals(UserRole.CUSTOMER, session.requirePrincipal().role());

      authentication.logout();
      long nextLogin = authentication.beginLoginAttempt();
      assertEquals(
          new AuthenticatedPrincipal(1, UserRole.FLIGHT_AGENT),
          authentication.login(
              nextLogin, personas.get(0).email(), personas.get(0).password().toCharArray()));
    }
  }

  private static Fixture fixture(Path databasePath) throws Exception {
    SQLiteDataSource dataSource =
        SqliteDataSourceFactory.create(new DatabaseSettings(databasePath));
    DatabaseMigrator.migrate(dataSource);
    EntityManagerFactory factory = JpaBootstrap.createEntityManagerFactory(dataSource);
    return new Fixture(
        dataSource,
        factory,
        new JpaTransactionBoundary<>(factory, data.jpa.access.JpaAccessRepositoryScope::new));
  }

  private record LoginFixture(String email, String password, UserRole role) {}

  private static final class Fixture implements AutoCloseable {
    private final SQLiteDataSource dataSource;
    private final EntityManagerFactory factory;
    private final JpaTransactionBoundary<AccessRepositoryScope> transactions;

    private Fixture(
        SQLiteDataSource dataSource,
        EntityManagerFactory factory,
        JpaTransactionBoundary<AccessRepositoryScope> transactions) {
      this.dataSource = dataSource;
      this.factory = factory;
      this.transactions = transactions;
    }

    @Override
    public void close() {
      factory.close();
    }
  }
}
