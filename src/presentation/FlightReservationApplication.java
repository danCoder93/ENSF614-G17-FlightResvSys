package presentation;

import business.application.access.AuthenticationService;
import business.application.access.CustomerService;
import business.application.access.RegistrationService;
import business.application.access.RoleManagementService;
import business.application.access.SessionManager;
import business.domain.access.AuthorizationPolicy;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import com.formdev.flatlaf.FlatLightLaf;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.jpa.access.JpaAccessRepositoryScope;
import data.security.Pbkdf2PasswordService;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import presentation.access.AccessErrorMessages;
import presentation.access.AccessFrame;

/** Application entry point and shared infrastructure lifecycle owner. */
public final class FlightReservationApplication {
  private static final Logger LOGGER =
      Logger.getLogger(FlightReservationApplication.class.getName());

  private FlightReservationApplication() {}

  public static void main(String[] args) {
    FlatLightLaf.setup();

    final EntityManagerFactory entityManagerFactory;
    try {
      var settings = DatabaseSettings.fromEnvironment();
      var dataSource = SqliteDataSourceFactory.create(settings);
      DatabaseMigrator.migrate(dataSource);
      entityManagerFactory = JpaBootstrap.createEntityManagerFactory(dataSource);
    } catch (Exception exception) {
      LOGGER.log(
          Level.SEVERE,
          "Application infrastructure startup failed: {0}",
          exception.getClass().getSimpleName());
      SwingUtilities.invokeLater(() -> showStartupError(exception));
      return;
    }

    SwingUtilities.invokeLater(() -> showApplication(entityManagerFactory));
  }

  private static void showApplication(EntityManagerFactory entityManagerFactory) {
    TransactionBoundary<AccessRepositoryScope> transactions =
        new JpaTransactionBoundary<>(entityManagerFactory, JpaAccessRepositoryScope::new);
    SessionManager session = new SessionManager();
    AuthorizationPolicy authorization = new AuthorizationPolicy();
    Pbkdf2PasswordService passwords = new Pbkdf2PasswordService();
    var authentication = new AuthenticationService(transactions, passwords, session);
    var registration =
        new RegistrationService(transactions, passwords, session, authorization, Clock.systemUTC());
    var customers = new CustomerService(transactions, session, authorization);
    var roleManagement = new RoleManagementService(transactions, session, authorization);
    AccessFrame frame =
        new AccessFrame(
            authentication,
            registration,
            customers,
            roleManagement,
            session,
            entityManagerFactory::close);
    frame.showWindow();
  }

  private static void showStartupError(Exception exception) {
    JOptionPane.showMessageDialog(
        null,
        AccessErrorMessages.startupFailure(exception),
        "Startup failed",
        JOptionPane.ERROR_MESSAGE);
  }
}
