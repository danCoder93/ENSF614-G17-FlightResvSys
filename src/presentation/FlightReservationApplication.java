package presentation;

import com.formdev.flatlaf.FlatLightLaf;
import data.jpa.JpaBootstrap;
import data.sqlite.DatabaseMigrator;
import data.sqlite.DatabaseSettings;
import data.sqlite.SqliteDataSourceFactory;
import jakarta.persistence.EntityManagerFactory;
import java.awt.BorderLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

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
      LOGGER.log(Level.SEVERE, "Application infrastructure startup failed", exception);
      SwingUtilities.invokeLater(() -> showStartupError(exception));
      return;
    }

    SwingUtilities.invokeLater(() -> showApplication(entityManagerFactory));
  }

  private static void showApplication(EntityManagerFactory entityManagerFactory) {
    JFrame frame = new JFrame("Flight Reservation System");
    frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
    frame.setLayout(new BorderLayout());
    frame.add(new JLabel("Flight Reservation System", SwingConstants.CENTER), BorderLayout.CENTER);
    frame.setSize(900, 600);
    frame.setLocationRelativeTo(null);
    frame.addWindowListener(
        new WindowAdapter() {
          @Override
          public void windowClosing(WindowEvent event) {
            frame.setEnabled(false);
            Thread.ofPlatform()
                .name("jpa-shutdown")
                .start(
                    () -> {
                      try {
                        entityManagerFactory.close();
                      } catch (RuntimeException exception) {
                        LOGGER.log(
                            Level.WARNING, "Could not close the JPA factory cleanly", exception);
                      } finally {
                        SwingUtilities.invokeLater(frame::dispose);
                      }
                    });
          }
        });
    frame.setVisible(true);
  }

  private static void showStartupError(Exception exception) {
    String detail =
        exception.getMessage() == null
            ? exception.getClass().getSimpleName()
            : exception.getMessage();
    JOptionPane.showMessageDialog(
        null,
        "The application could not initialize its local database.\n\n" + detail,
        "Startup failed",
        JOptionPane.ERROR_MESSAGE);
  }
}
