package presentation.access;

import business.application.access.AuthenticationService;
import business.application.access.CustomerService;
import business.application.access.RegistrationService;
import business.application.access.RoleManagementService;
import business.domain.access.AuthenticatedPrincipal;
import business.interfaces.access.CurrentSession;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;

/** One shared Swing window for login, registration, and role-permitted Package A views. */
public final class AccessFrame extends JFrame {
  private static final Logger LOGGER = Logger.getLogger(AccessFrame.class.getName());
  private static final String LOGIN_CARD = "login";
  private static final String REGISTRATION_CARD = "registration";
  private static final String HOME_CARD = "home";

  private final AuthenticationService authentication;
  private final RegistrationService registration;
  private final CustomerService customers;
  private final RoleManagementService roleManagement;
  private final CurrentSession session;
  private final Runnable closeInfrastructure;
  private final AccessTasks tasks;
  private final CardLayout cardLayout = new CardLayout();
  private final JPanel cards = new JPanel(cardLayout);
  private final LoginPanel loginPanel;
  private final RegistrationPanel registrationPanel;
  private final JButton logout = new JButton("Log out");
  private final JLabel globalStatus = new JLabel(" ");
  private JPanel homePanel;
  private JTabbedPane tabs;
  private MyProfilePanel myProfilePanel;
  private CustomersPanel customersPanel;
  private ManageUsersPanel manageUsersPanel;
  private boolean assistedRegistration;
  private boolean shuttingDown;
  private long homeGeneration;

  public AccessFrame(
      AuthenticationService authentication,
      RegistrationService registration,
      CustomerService customers,
      RoleManagementService roleManagement,
      CurrentSession session,
      Runnable closeInfrastructure) {
    super("Flight Reservation System");
    if (!SwingUtilities.isEventDispatchThread()) {
      throw new IllegalStateException("AccessFrame must be created on the event-dispatch thread.");
    }
    this.authentication = Objects.requireNonNull(authentication, "authentication");
    this.registration = Objects.requireNonNull(registration, "registration");
    this.customers = Objects.requireNonNull(customers, "customers");
    this.roleManagement = Objects.requireNonNull(roleManagement, "roleManagement");
    this.session = Objects.requireNonNull(session, "session");
    this.closeInfrastructure = Objects.requireNonNull(closeInfrastructure, "closeInfrastructure");
    this.tasks = new AccessTasks(session);
    this.loginPanel = new LoginPanel(this::submitLogin, this::showSelfRegistration);
    this.registrationPanel =
        new RegistrationPanel(this::submitRegistration, this::backFromRegistration);

    cards.add(loginPanel, LOGIN_CARD);
    cards.add(registrationPanel, REGISTRATION_CARD);
    setLayout(new BorderLayout());
    add(cards, BorderLayout.CENTER);
    logout.setName("access.logout");
    logout.addActionListener(event -> logOut());
    JPanel header = new JPanel(new BorderLayout(12, 0));
    header.add(new JLabel("Flight Reservation System"), BorderLayout.WEST);
    header.add(globalStatus, BorderLayout.CENTER);
    header.add(logout, BorderLayout.EAST);
    add(header, BorderLayout.NORTH);
    logout.setVisible(false);
    setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
    setSize(960, 650);
    setLocationRelativeTo(null);
    tasks.addStateListener(this::updateBusyState);
    addWindowListener(
        new WindowAdapter() {
          @Override
          public void windowClosing(WindowEvent event) {
            beginShutdown();
          }
        });
    showLogin(null);
  }

  public void showWindow() {
    setVisible(true);
  }

  private void submitLogin(String email, char[] password) {
    final long generation;
    try {
      generation = authentication.beginLoginAttempt();
    } catch (RuntimeException exception) {
      Arrays.fill(password, '\0');
      loginPanel.setStatus(AccessErrorMessages.forFailure(exception));
      return;
    }
    tasks.submit(
        generation,
        false,
        () -> authentication.login(generation, email, password),
        this::showHome,
        failure -> {
          if (session.principal().isPresent()) {
            authentication.logout();
            showLogin(email);
          }
          loginPanel.setStatus(AccessErrorMessages.forFailure(failure));
        },
        () -> Arrays.fill(password, '\0'));
  }

  private void submitRegistration(RegistrationService.Command command) {
    long generation = session.generation();
    boolean assisted = assistedRegistration;
    tasks.submit(
        generation,
        true,
        () -> assisted ? registration.registerAssisted(command) : registration.register(command),
        receipt -> {
          if (assisted) {
            showHomeForCustomers();
          } else {
            showLogin(receipt.emailNormalized());
            loginPanel.setStatus("Account created. Sign in to continue.");
          }
        },
        failure -> registrationPanel.setStatus(AccessErrorMessages.forFailure(failure)),
        command::close);
  }

  private void showSelfRegistration() {
    assistedRegistration = false;
    registrationPanel.clearForm();
    cardLayout.show(cards, REGISTRATION_CARD);
  }

  private void backFromRegistration() {
    registrationPanel.clearForm();
    if (assistedRegistration && session.principal().isPresent()) {
      cardLayout.show(cards, HOME_CARD);
    } else {
      showLogin(null);
    }
  }

  private void showLogin(String email) {
    removeHome();
    logout.setVisible(false);
    registrationPanel.clearForm();
    loginPanel.clearProtectedState();
    loginPanel.setEmail(email);
    loginPanel.setBusy(tasks.isBusy());
    cardLayout.show(cards, LOGIN_CARD);
  }

  private void showHome(AuthenticatedPrincipal principal) {
    showHome(principal, AccessNavigation.Section.MY_PROFILE);
  }

  private void showHome(
      AuthenticatedPrincipal principal, AccessNavigation.Section preferredSection) {
    if (session.principal().isEmpty() || !session.principal().orElseThrow().equals(principal)) {
      return;
    }
    removeHome();
    assistedRegistration = false;
    homeGeneration = session.generation();
    tabs = new JTabbedPane();
    for (AccessNavigation.Section section : AccessNavigation.sectionsFor(principal)) {
      switch (section) {
        case MY_PROFILE -> {
          myProfilePanel = createMyProfilePanel();
          tabs.addTab("My Profile", myProfilePanel);
        }
        case CUSTOMERS -> {
          customersPanel = createCustomersPanel();
          tabs.addTab("Customers", customersPanel);
        }
        case MANAGE_USERS -> {
          manageUsersPanel = createManageUsersPanel();
          tabs.addTab("Manage Users", manageUsersPanel);
        }
      }
    }
    switch (preferredSection) {
      case MY_PROFILE -> tabs.setSelectedComponent(myProfilePanel);
      case CUSTOMERS -> {
        if (customersPanel != null) {
          tabs.setSelectedComponent(customersPanel);
        }
      }
      case MANAGE_USERS -> {
        if (manageUsersPanel != null) {
          tabs.setSelectedComponent(manageUsersPanel);
        }
      }
    }
    homePanel = new JPanel(new BorderLayout());
    homePanel.add(tabs, BorderLayout.CENTER);
    cards.add(homePanel, HOME_CARD);
    logout.setVisible(true);
    globalStatus.setText(" ");
    cardLayout.show(cards, HOME_CARD);
    tabs.addChangeListener(
        event -> {
          if (tabs.getSelectedComponent() == myProfilePanel) {
            loadMyProfile();
          } else if (tabs.getSelectedComponent() == customersPanel) {
            loadCustomers();
          } else if (tabs.getSelectedComponent() == manageUsersPanel) {
            loadAccounts();
          }
        });
    SwingUtilities.invokeLater(this::loadSelectedSection);
  }

  private void showHomeForCustomers() {
    AuthenticatedPrincipal principal = session.requirePrincipal();
    showHome(principal, AccessNavigation.Section.CUSTOMERS);
  }

  private void loadSelectedSection() {
    if (tabs == null) {
      return;
    }
    if (tabs.getSelectedComponent() == customersPanel) {
      loadCustomers();
    } else if (tabs.getSelectedComponent() == manageUsersPanel) {
      loadAccounts();
    } else {
      loadMyProfile();
    }
  }

  private MyProfilePanel createMyProfilePanel() {
    return new MyProfilePanel(
        edit ->
            submit(
                homeGeneration,
                true,
                () ->
                    customers.updateProfile(
                        edit.customerId(), edit.expectedVersion(), edit.details()),
                updated -> {
                  myProfilePanel.display(updated);
                  myProfilePanel.setStatus("Profile saved.");
                },
                failure -> myProfilePanel.setStatus(AccessErrorMessages.forFailure(failure))),
        failure -> myProfilePanel.setStatus(AccessErrorMessages.forFailure(failure)),
        this::loadMyProfile);
  }

  private CustomersPanel createCustomersPanel() {
    return new CustomersPanel(
        this::loadCustomers,
        this::loadCustomer,
        edit ->
            submit(
                homeGeneration,
                true,
                () ->
                    customers.updateProfile(
                        edit.customerId(), edit.expectedVersion(), edit.details()),
                updated -> {
                  customersPanel.showCustomer(updated);
                  customersPanel.setStatus("Customer profile saved.");
                },
                failure -> customersPanel.setStatus(AccessErrorMessages.forFailure(failure))),
        this::showAssistedRegistration,
        failure -> customersPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private ManageUsersPanel createManageUsersPanel() {
    return new ManageUsersPanel(
        this::loadAccounts,
        request ->
            submit(
                homeGeneration,
                true,
                () ->
                    roleManagement.promote(
                        request.accountId(), request.expectedVersion(), request.targetRole()),
                ignored -> {
                  manageUsersPanel.setStatus("Role updated. It takes effect at the next login.");
                  SwingUtilities.invokeLater(this::loadAccounts);
                },
                failure -> manageUsersPanel.setStatus(AccessErrorMessages.forFailure(failure))),
        failure -> manageUsersPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadMyProfile() {
    if (myProfilePanel == null) {
      return;
    }
    submit(
        homeGeneration,
        false,
        customers::getMyProfileView,
        myProfilePanel::display,
        failure -> myProfilePanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadCustomers() {
    if (customersPanel == null) {
      return;
    }
    submit(
        homeGeneration,
        false,
        customers::listCustomers,
        customersPanel::showCustomers,
        failure -> customersPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadCustomer(long customerId) {
    submit(
        homeGeneration,
        false,
        () -> customers.getCustomer(customerId),
        customersPanel::showCustomer,
        failure -> customersPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadAccounts() {
    if (manageUsersPanel == null) {
      return;
    }
    submit(
        homeGeneration,
        false,
        roleManagement::listAccounts,
        manageUsersPanel::showAccounts,
        failure -> manageUsersPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private <T> void submit(
      long generation,
      boolean mutation,
      Callable<T> work,
      Consumer<T> success,
      Consumer<Throwable> failure) {
    boolean accepted = tasks.submit(generation, mutation, work, success, failure, () -> {});
    if (accepted) {
      globalStatus.setText(" ");
    } else if (generation == session.generation()
        && generation == homeGeneration
        && session.principal().isPresent()) {
      globalStatus.setText("Another request is in progress. Please wait and try again.");
    }
  }

  private void showAssistedRegistration() {
    assistedRegistration = true;
    registrationPanel.clearForm();
    cardLayout.show(cards, REGISTRATION_CARD);
  }

  private void logOut() {
    if (!AccessNavigation.canLogout(session.principal().orElse(null), tasks.mutationRunning())) {
      return;
    }
    authentication.logout();
    registrationPanel.clearSecrets();
    showLogin(null);
  }

  private void updateBusyState(AccessTasks.State state) {
    loginPanel.setBusy(state.busy());
    registrationPanel.setBusy(state.busy());
    if (myProfilePanel != null) {
      myProfilePanel.setBusy(state.busy());
    }
    if (customersPanel != null) {
      customersPanel.setBusy(state.busy());
    }
    if (manageUsersPanel != null) {
      manageUsersPanel.setBusy(state.busy());
    }
    if (tabs != null) {
      tabs.setEnabled(!state.busy());
    }
    logout.setEnabled(
        AccessNavigation.canLogout(session.principal().orElse(null), state.mutationRunning()));
  }

  private void removeHome() {
    if (homePanel != null) {
      cards.remove(homePanel);
      homePanel = null;
      tabs = null;
      myProfilePanel = null;
      customersPanel = null;
      manageUsersPanel = null;
    }
  }

  private void beginShutdown() {
    if (shuttingDown) {
      return;
    }
    shuttingDown = true;
    tasks.stopAccepting();
    authentication.logout();
    registrationPanel.clearForm();
    setEnabled(false);
    Thread.ofPlatform()
        .name("package-a-access-shutdown")
        .start(
            () -> {
              try {
                tasks.close();
                closeInfrastructure.run();
              } catch (RuntimeException exception) {
                LOGGER.log(
                    Level.WARNING,
                    "Application shutdown failed: {0}",
                    exception.getClass().getSimpleName());
              } finally {
                SwingUtilities.invokeLater(this::dispose);
              }
            });
  }
}
