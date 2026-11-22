package data.jpa.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.application.access.AuthenticationService;
import business.application.access.RoleManagementService;
import business.application.access.SessionManager;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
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
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class RolePromotionFlowTest {
  @Test
  void promotionsPreserveIdentityReservationHistoryAndApplyAtNextLogin(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("promotion-flow.db"))) {
      var customerSession = new SessionManager();
      var customerAuth =
          new AuthenticationService(
              fixture.transactions, new Pbkdf2PasswordService(), customerSession);
      var login = customerAuth.beginLoginAttempt();
      var customerPrincipal =
          customerAuth.login(
              login, "demo.customer01@flight-resv.test", "Demo-Customer-01-2026!".toCharArray());
      assertEquals(UserRole.CUSTOMER, customerPrincipal.role());
      List<String> reservationState =
          rows(
              fixture.dataSource.getConnection(),
              "SELECT reservation_id,customer_id,status,current_revision_no FROM reservation ORDER BY reservation_id");
      int profileCount = fixture.transactions.execute(scope -> scope.customers().list().size());

      var adminSession = new SessionManager();
      long adminAttempt = adminSession.beginLoginAttempt();
      adminSession.establishIfCurrent(
          adminAttempt, new AuthenticatedPrincipal(5, UserRole.SYSTEM_ADMINISTRATOR));
      var roleService =
          new RoleManagementService(fixture.transactions, adminSession, new AuthorizationPolicy());
      var firstPromotion = roleService.promote(1, 0, UserRole.FLIGHT_AGENT);
      assertEquals(UserRole.FLIGHT_AGENT, firstPromotion.role());
      assertEquals(UserRole.CUSTOMER, customerSession.requirePrincipal().role());
      assertEquals(
          "EMP-000001",
          fixture.transactions.execute(
              scope -> scope.staff().findByAccountId(1).orElseThrow().employeeNumber()));

      customerAuth.logout();
      long nextLogin = customerAuth.beginLoginAttempt();
      assertEquals(
          new AuthenticatedPrincipal(1, UserRole.FLIGHT_AGENT),
          customerAuth.login(
              nextLogin,
              "demo.customer01@flight-resv.test",
              "Demo-Customer-01-2026!".toCharArray()));
      var elevated =
          roleService.promote(1, firstPromotion.version(), UserRole.SYSTEM_ADMINISTRATOR);
      assertEquals(UserRole.SYSTEM_ADMINISTRATOR, elevated.role());
      assertEquals(
          "EMP-000001",
          fixture.transactions.execute(
              scope -> scope.staff().findByAccountId(1).orElseThrow().employeeNumber()));
      assertEquals(
          reservationState,
          rows(
              fixture.dataSource.getConnection(),
              "SELECT reservation_id,customer_id,status,current_revision_no FROM reservation ORDER BY reservation_id"));
      int profilesAfterPromotions =
          fixture.transactions.execute(scope -> scope.customers().list().size());
      assertEquals(profileCount, profilesAfterPromotions);
    }
  }

  @Test
  void failedStaffInsertRollsBackTheAccountRoleChange(@TempDir Path dir) throws Exception {
    try (Fixture fixture = fixture(dir.resolve("promotion-rollback.db"))) {
      try (Connection connection = fixture.dataSource.getConnection();
          Statement statement = connection.createStatement()) {
        statement.execute(
            "CREATE TRIGGER fail_staff_account_two BEFORE INSERT ON staff_profile "
                + "WHEN NEW.account_id=2 "
                + "BEGIN SELECT RAISE(ABORT, 'forced staff insert failure'); END");
      }
      var session = new SessionManager();
      long attempt = session.beginLoginAttempt();
      session.establishIfCurrent(
          attempt, new AuthenticatedPrincipal(5, UserRole.SYSTEM_ADMINISTRATOR));
      var service =
          new RoleManagementService(fixture.transactions, session, new AuthorizationPolicy());

      assertThrows(
          PersistenceFailure.class, () -> service.promote(2, 0, UserRole.SYSTEM_ADMINISTRATOR));

      assertEquals(
          "CUSTOMER", text(fixture.dataSource, "SELECT role FROM user_account WHERE account_id=2"));
      assertEquals(
          0, scalar(fixture.dataSource, "SELECT count(*) FROM staff_profile WHERE account_id=2"));
      assertEquals(3, scalar(fixture.dataSource, "SELECT count(*) FROM reservation"));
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

  private static List<String> rows(Connection connection, String sql) throws Exception {
    try (connection;
        Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      java.util.ArrayList<String> rows = new java.util.ArrayList<>();
      while (result.next()) {
        rows.add(
            result.getLong(1)
                + "|"
                + result.getLong(2)
                + "|"
                + result.getString(3)
                + "|"
                + result.getInt(4));
      }
      return List.copyOf(rows);
    }
  }

  private static String text(SQLiteDataSource dataSource, String sql) throws Exception {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      result.next();
      return result.getString(1);
    }
  }

  private static int scalar(SQLiteDataSource dataSource, String sql) throws Exception {
    try (Connection connection = dataSource.getConnection();
        Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      result.next();
      return result.getInt(1);
    }
  }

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
