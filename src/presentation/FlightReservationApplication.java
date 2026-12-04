package presentation;

import business.application.access.AuthenticationService;
import business.application.access.CustomerService;
import business.application.access.RegistrationService;
import business.application.access.RoleManagementService;
import business.application.access.SessionManager;
import business.application.flight.FlightAdminService;
import business.application.flight.FlightSearchService;
import business.application.payment.PaymentService;
import business.application.payment.SimulatedPaymentGateway;
import business.application.promotion.PromotionService;
import business.application.reservation.ReservationService;
import business.domain.access.AuthorizationPolicy;
import business.interfaces.access.AccessRepositoryScope;
import business.interfaces.flight.FlightRepositoryScope;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.promotion.PromotionRepositoryScope;
import com.formdev.flatlaf.FlatLightLaf;
import data.jpa.JpaBootstrap;
import data.jpa.JpaTransactionBoundary;
import data.jpa.access.JpaAccessRepositoryScope;
import data.jpa.flight.JpaFlightRepositoryScope;
import data.jpa.payment.JpaPaymentRepository;
import data.jpa.promotion.JpaPromotionRepositoryScope;
import data.jpa.reservation.JpaReservationRepository;
import data.security.Pbkdf2PasswordService;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.random.RandomGenerator;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import presentation.access.AccessErrorMessages;
import presentation.access.AccessFrame;
import presentation.access.AccessTasks;
import presentation.access.ApplicationShutdownCoordinator;
import presentation.access.PromotionDeliveryQueue;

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

    ApplicationRuntime runtime;
    try {
      runtime = createApplicationRuntime(entityManagerFactory);
    } catch (RuntimeException exception) {
      entityManagerFactory.close();
      LOGGER.log(
          Level.SEVERE,
          "Application composition failed: {0}",
          exception.getClass().getSimpleName());
      SwingUtilities.invokeLater(() -> showStartupError(exception));
      return;
    }
    SwingUtilities.invokeLater(() -> showApplication(runtime));
  }

  private static ApplicationRuntime createApplicationRuntime(
      EntityManagerFactory entityManagerFactory) {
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
    TransactionBoundary<FlightRepositoryScope> flightTransactions =
        new JpaTransactionBoundary<>(entityManagerFactory, JpaFlightRepositoryScope::new);
    var flights = new FlightSearchService(flightTransactions, session, authorization);
    var flightAdmin =
        new FlightAdminService(flightTransactions, session, authorization, Clock.systemUTC());
    var reservations =
        new ReservationService(
            new JpaTransactionBoundary<>(entityManagerFactory, JpaReservationRepository::new),
            session,
            authorization,
            Clock.systemUTC());
    var payments =
        new PaymentService(
            new JpaTransactionBoundary<>(entityManagerFactory, JpaPaymentRepository::new),
            new SimulatedPaymentGateway(),
            session,
            authorization,
            Clock.systemUTC());
    Clock promotionClock = Clock.systemDefaultZone();
    TransactionBoundary<PromotionRepositoryScope> promotionTransactions =
        new JpaTransactionBoundary<>(
            entityManagerFactory, entityManager -> new JpaPromotionRepositoryScope(entityManager));
    var promotions =
        new PromotionService(
            promotionTransactions, session, promotionClock, RandomGenerator.getDefault());
    AtomicReference<Thread> ioWorkerThread = new AtomicReference<>();
    ExecutorService ioWorker =
        Executors.newSingleThreadExecutor(
            task -> {
              Thread worker = Thread.ofPlatform().name("flight-reservation-io").unstarted(task);
              ioWorkerThread.set(worker);
              return worker;
            });
    var deliveryQueue =
        new PromotionDeliveryQueue(
            ioWorker,
            () -> Thread.currentThread() == ioWorkerThread.get(),
            promotions::persistDelivery);
    var tasks = new AccessTasks(session, ioWorker, false);
    var shutdownCoordinator =
        new ApplicationShutdownCoordinator(
            tasks,
            deliveryQueue,
            ioWorker,
            () -> Thread.currentThread() == ioWorkerThread.get(),
            entityManagerFactory::close);
    String initialStatus = " ";
    try {
      promotions.selectionCheck();
    } catch (RuntimeException failure) {
      LOGGER.log(
          Level.WARNING,
          "Monthly promotion startup check failed: {0}",
          failure.getClass().getSimpleName());
      initialStatus = "Monthly promotions are temporarily unavailable. You can still sign in.";
    }
    return new ApplicationRuntime(
        authentication,
        registration,
        customers,
        roleManagement,
        flights,
        flightAdmin,
        reservations,
        payments,
        session,
        tasks,
        promotions,
        deliveryQueue,
        promotionClock,
        shutdownCoordinator,
        entityManagerFactory,
        initialStatus);
  }

  private static void showApplication(ApplicationRuntime runtime) {
    AccessFrame frame =
        new AccessFrame(
            runtime.authentication(),
            runtime.registration(),
            runtime.customers(),
            runtime.roleManagement(),
            runtime.flights(),
            runtime.flightAdmin(),
            runtime.reservations(),
            runtime.payments(),
            runtime.session(),
            runtime.tasks(),
            runtime.promotions(),
            runtime.deliveries(),
            runtime.promotionClock(),
            runtime.shutdownCoordinator(),
            runtime.initialStatus());
    frame.showWindow();
  }

  private record ApplicationRuntime(
      AuthenticationService authentication,
      RegistrationService registration,
      CustomerService customers,
      RoleManagementService roleManagement,
      FlightSearchService flights,
      FlightAdminService flightAdmin,
      ReservationService reservations,
      PaymentService payments,
      SessionManager session,
      AccessTasks tasks,
      PromotionService promotions,
      PromotionDeliveryQueue deliveries,
      Clock promotionClock,
      ApplicationShutdownCoordinator shutdownCoordinator,
      EntityManagerFactory entityManagerFactory,
      String initialStatus) {}

  private static void showStartupError(Exception exception) {
    JOptionPane.showMessageDialog(
        null,
        AccessErrorMessages.startupFailure(exception),
        "Startup failed",
        JOptionPane.ERROR_MESSAGE);
  }
}
