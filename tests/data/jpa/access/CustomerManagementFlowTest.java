package data.jpa.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.application.access.CustomerService;
import business.application.access.SessionManager;
import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.account.UserRole;
import business.domain.customer.PersonalDetails;
import business.interfaces.access.AccessRepositoryScope;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

class CustomerManagementFlowTest {
  @Test
  void ownerAndStaffEditsPreserveAuthenticationAndStaffIdentity(@TempDir Path dir)
      throws Exception {
    try (Fixture fixture = fixture(dir.resolve("customer-management.db"))) {
      CustomerService customerService =
          new CustomerService(
              fixture.transactions, authenticated(1, UserRole.CUSTOMER), new AuthorizationPolicy());
      var original = customerService.getMyProfile();
      var ownerDetails =
          new PersonalDetails("Avery Owner", "Morgan", "avery-contact@example.test", null);
      var ownerUpdated =
          customerService.updateProfile(original.customerId(), original.version(), ownerDetails);

      assertThrows(
          AccessFailure.class,
          () ->
              customerService.updateProfile(
                  original.customerId(), original.version(), original.details()));
      assertEquals(ownerDetails, customerService.getMyProfile().details());

      CustomerService staffService =
          new CustomerService(
              fixture.transactions,
              authenticated(4, UserRole.FLIGHT_AGENT),
              new AuthorizationPolicy());
      assertEquals(5, staffService.listCustomers().size());
      var staffDetails =
          new PersonalDetails(
              "Avery Assisted", "Morgan", "assisted@example.test", "+1 403 555 0100");
      var staffUpdated =
          staffService.updateProfile(
              ownerUpdated.customerId(), ownerUpdated.version(), staffDetails);
      assertEquals(staffDetails, staffUpdated.details());

      try (Connection connection = fixture.dataSource.getConnection()) {
        assertEquals(
            "demo.customer01@flight-resv.test",
            text(connection, "SELECT email_normalized FROM user_account WHERE account_id=1"));
        assertEquals(
            "pbkdf2-sha256$600000$7E6x0n_bMqAY_E1PRAJpTw$boM_mQ_u9oZYZ81ky2cZ-CBDRCG-aFwK2W5pq97CFAw",
            text(connection, "SELECT password_verifier FROM user_account WHERE account_id=1"));
        assertEquals(
            "CUSTOMER", text(connection, "SELECT role FROM user_account WHERE account_id=1"));
        assertEquals(
            1,
            scalar(
                connection,
                "SELECT count(*) FROM customer_profile WHERE customer_id=? AND account_id=1 "
                    + "AND profile_status='ACTIVE' AND first_name='Avery Assisted'",
                ownerUpdated.customerId()));
        assertEquals(
            "EMP-000004",
            text(connection, "SELECT employee_number FROM staff_profile WHERE account_id=4"));
      }
    }
  }

  private static SessionManager authenticated(long accountId, UserRole role) {
    var session = new SessionManager();
    long attempt = session.beginLoginAttempt();
    session.establishIfCurrent(attempt, new AuthenticatedPrincipal(accountId, role));
    return session;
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

  private static String text(Connection connection, String sql) throws Exception {
    try (PreparedStatement statement = connection.prepareStatement(sql);
        ResultSet result = statement.executeQuery()) {
      if (!result.next()) {
        throw new IllegalStateException("Expected one row");
      }
      return result.getString(1);
    }
  }

  private static int scalar(Connection connection, String sql, long id) throws Exception {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setLong(1, id);
      try (ResultSet result = statement.executeQuery()) {
        if (!result.next()) {
          throw new IllegalStateException("Expected one row");
        }
        return result.getInt(1);
      }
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
