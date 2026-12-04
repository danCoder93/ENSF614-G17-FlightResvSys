package presentation.access;

import business.application.access.AuthenticationService;
import business.application.access.CustomerService;
import business.application.access.RegistrationService;
import business.application.access.RoleManagementService;
import business.application.flight.FlightAdminService;
import business.application.flight.FlightSearchService;
import business.application.payment.PaymentService;
import business.application.promotion.PromotionService;
import business.application.reservation.ReservationService;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.account.UserRole;
import business.domain.flight.AircraftOption;
import business.domain.flight.AircraftUpdateCommand;
import business.domain.flight.FlightDetails;
import business.domain.flight.FlightScheduleStatus;
import business.domain.flight.FlightSearchCriteria;
import business.domain.flight.FlightSortStrategy;
import business.domain.flight.FlightSummary;
import business.domain.payment.PaymentRecord;
import business.domain.flight.RouteOption;
import business.domain.flight.RouteUpdateCommand;
import business.domain.reservation.Reservation;
import business.domain.reservation.ReservationRevision;
import business.interfaces.access.CurrentSession;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import presentation.flight.AddFlightDialog;
import presentation.flight.AircraftDialog;
import presentation.flight.EditFlightDialog;
import presentation.flight.FlightAdminPanel;
import presentation.flight.FlightSchedulesPanel;
import presentation.flight.FlightsPanel;
import presentation.flight.ManageAircraftPanel;
import presentation.flight.ManageFlightsPanel;
import presentation.flight.ManageRoutesPanel;
import presentation.flight.RouteDialog;
import presentation.reservation.BookingDialog;
import presentation.reservation.PaymentDialog;
import presentation.reservation.ReservationsPanel;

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
  private final FlightSearchService flights;
  private final FlightAdminService flightAdmin;
  private final ReservationService reservations;
  private final PaymentService payments;
  private final CurrentSession session;
  private final PromotionDeliveryQueue promotionDeliveries;
  private final PromotionNotificationController promotionController;
  private final AccessLifecycleCoordinator lifecycle;
  private final javax.swing.Timer promotionMonthTimer;
  private final AccessTasks tasks;
  private final CardLayout cardLayout = new CardLayout();
  private final JPanel cards = new JPanel(cardLayout);
  private final LoginPanel loginPanel;
  private final RegistrationPanel registrationPanel;
  private final JButton logout = new JButton("Log out");
  private final JLabel globalStatus = new JLabel(" ");
  private AccessTasks.State accessTaskState = new AccessTasks.State(false, false);
  private PromotionDeliveryQueue.ReceiptState receiptState =
      new PromotionDeliveryQueue.ReceiptState(0, 0, 0, true);
  private JPanel homePanel;
  private JTabbedPane tabs;
  private MyProfilePanel myProfilePanel;
  private FlightsPanel flightsPanel;
  private FlightSchedulesPanel schedulesPanel;
  private ReservationsPanel reservationsPanel;
  private CustomersPanel customersPanel;
  private FlightAdminPanel flightAdminPanel;
  private ManageFlightsPanel manageFlightsPanel;
  private ManageRoutesPanel manageRoutesPanel;
  private ManageAircraftPanel manageAircraftPanel;
  private ManageUsersPanel manageUsersPanel;
  private boolean assistedRegistration;
  private boolean shuttingDown;
  private boolean logoutDraining;
  private long homeGeneration;

  public AccessFrame(
      AuthenticationService authentication,
      RegistrationService registration,
      CustomerService customers,
      RoleManagementService roleManagement,
      FlightSearchService flights,
      FlightAdminService flightAdmin,
      ReservationService reservations,
      PaymentService payments,
      CurrentSession session,
      AccessTasks tasks,
      PromotionService promotions,
      PromotionDeliveryQueue promotionDeliveries,
      Clock promotionClock,
      ApplicationShutdownCoordinator shutdownCoordinator,
      String initialStatus) {
    super("Flight Reservation System");
    if (!SwingUtilities.isEventDispatchThread()) {
      throw new IllegalStateException("AccessFrame must be created on the event-dispatch thread.");
    }
    this.authentication = Objects.requireNonNull(authentication, "authentication");
    this.registration = Objects.requireNonNull(registration, "registration");
    this.customers = Objects.requireNonNull(customers, "customers");
    this.roleManagement = Objects.requireNonNull(roleManagement, "roleManagement");
    this.flights = Objects.requireNonNull(flights, "flights");
    this.flightAdmin = Objects.requireNonNull(flightAdmin, "flightAdmin");
    this.reservations = Objects.requireNonNull(reservations, "reservations");
    this.payments = Objects.requireNonNull(payments, "payments");
    this.session = Objects.requireNonNull(session, "session");
    this.tasks = Objects.requireNonNull(tasks, "tasks");
    this.promotionDeliveries = Objects.requireNonNull(promotionDeliveries, "promotionDeliveries");
    this.lifecycle =
        new AccessLifecycleCoordinator(this.tasks, this.promotionDeliveries, shutdownCoordinator);
    this.loginPanel = new LoginPanel(this::submitLogin, this::showSelfRegistration);
    this.registrationPanel =
        new RegistrationPanel(this::submitRegistration, this::backFromRegistration);
    PromotionNotificationDialog promotionDialog = new PromotionNotificationDialog(this);
    this.promotionController =
        new PromotionNotificationController(
            Objects.requireNonNull(promotions, "promotions"),
            this.session,
            this.tasks,
            this.promotionDeliveries,
            Objects.requireNonNull(promotionClock, "promotionClock"),
            promotionDialog,
            globalStatus::setText);
    this.promotionMonthTimer =
        new javax.swing.Timer(30_000, event -> promotionController.onMonthTick());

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
    tasks.addStateListener(
        state -> {
          accessTaskState = state;
          updateBusyState(state);
        });
    promotionDeliveries.addStateListener(this::updateReceiptState);
    addWindowListener(
        new WindowAdapter() {
          @Override
          public void windowClosing(WindowEvent event) {
            beginShutdown();
          }
        });
    addWindowFocusListener(promotionFocusListener(promotionController::onFocusRegained));
    showLogin(null);
    if (initialStatus != null && !initialStatus.isBlank()) {
      globalStatus.setText(initialStatus);
    }
  }

  public void showWindow() {
    setVisible(true);
    promotionMonthTimer.start();
  }

  static WindowFocusListener promotionFocusListener(Runnable onFocusRegained) {
    Objects.requireNonNull(onFocusRegained, "onFocusRegained");
    return new WindowFocusListener() {
      @Override
      public void windowGainedFocus(java.awt.event.WindowEvent event) {
        onFocusRegained.run();
      }

      @Override
      public void windowLostFocus(java.awt.event.WindowEvent event) {
        // Promotion checks are triggered only when the application regains focus.
      }
    };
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
        case FLIGHTS -> {
          flightsPanel = createFlightsPanel();
          tabs.addTab("Flights", flightsPanel);
        }
        case SCHEDULES -> {
          schedulesPanel = createSchedulesPanel();
          tabs.addTab("Schedules", schedulesPanel);
        }
        case RESERVATIONS -> {
          reservationsPanel = createReservationsPanel(principal.role());
          tabs.addTab(
              principal.role() == UserRole.CUSTOMER ? "My Bookings" : "Reservations",
              reservationsPanel);
        }
        case CUSTOMERS -> {
          customersPanel = createCustomersPanel();
          tabs.addTab("Customers", customersPanel);
        }
        case MANAGE_FLIGHTS -> {
          flightAdminPanel = createFlightAdminPanel();
          tabs.addTab("Manage Flights", flightAdminPanel);
        }
        case MANAGE_USERS -> {
          manageUsersPanel = createManageUsersPanel();
          tabs.addTab("Manage Users", manageUsersPanel);
        }
      }
    }
    switch (preferredSection) {
      case MY_PROFILE -> tabs.setSelectedComponent(myProfilePanel);
      case FLIGHTS -> {
        if (flightsPanel != null) {
          tabs.setSelectedComponent(flightsPanel);
        }
      }
      case SCHEDULES -> {
        if (schedulesPanel != null) {
          tabs.setSelectedComponent(schedulesPanel);
        }
      }
      case RESERVATIONS -> {
        if (reservationsPanel != null) tabs.setSelectedComponent(reservationsPanel);
      }
      case CUSTOMERS -> {
        if (customersPanel != null) {
          tabs.setSelectedComponent(customersPanel);
        }
      }
      case MANAGE_FLIGHTS -> {
        if (flightAdminPanel != null) {
          tabs.setSelectedComponent(flightAdminPanel);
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
          } else if (tabs.getSelectedComponent() == flightsPanel) {
            loadFlights();
          } else if (tabs.getSelectedComponent() == schedulesPanel) {
            loadSchedules();
          } else if (tabs.getSelectedComponent() == reservationsPanel) {
            loadReservations();
          } else if (tabs.getSelectedComponent() == customersPanel) {
            loadCustomers();
          } else if (tabs.getSelectedComponent() == flightAdminPanel) {
            flightAdminPanel.loadSelectedTab();
          } else if (tabs.getSelectedComponent() == manageUsersPanel) {
            loadAccounts();
          }
        });
    SwingUtilities.invokeLater(
        () -> {
          loadSelectedSection();
          promotionController.onSessionReady();
        });
  }

  private void showHomeForCustomers() {
    AuthenticatedPrincipal principal = session.requirePrincipal();
    showHome(principal, AccessNavigation.Section.CUSTOMERS);
  }

  private void loadSelectedSection() {
    if (tabs == null) {
      return;
    }
    if (tabs.getSelectedComponent() == flightsPanel) {
      loadFlights();
    } else if (tabs.getSelectedComponent() == schedulesPanel) {
      loadSchedules();
    } else if (tabs.getSelectedComponent() == reservationsPanel) {
      loadReservations();
    } else if (tabs.getSelectedComponent() == customersPanel) {
      loadCustomers();
    } else if (tabs.getSelectedComponent() == flightAdminPanel) {
      flightAdminPanel.loadSelectedTab();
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

  private FlightsPanel createFlightsPanel() {
    return new FlightsPanel(
        this::searchFlights,
        this::loadFlightDetails,
        session.requirePrincipal().role() == UserRole.CUSTOMER ? this::createBooking : null);
  }

  private FlightSchedulesPanel createSchedulesPanel() {
    return new FlightSchedulesPanel(this::searchSchedules);
  }

  private FlightAdminPanel createFlightAdminPanel() {
    manageFlightsPanel =
        new ManageFlightsPanel(
            this::loadAdminFlights,
            this::openAddFlightDialog,
            this::openEditFlightDialog,
            this::confirmRemoveFlight);
    manageRoutesPanel =
        new ManageRoutesPanel(
            this::loadAdminRoutes,
            this::openAddRouteDialog,
            this::openEditRouteDialog,
            this::toggleRouteStatus);
    manageAircraftPanel =
        new ManageAircraftPanel(
            this::loadAdminAircraft,
            this::openAddAircraftDialog,
            this::openEditAircraftDialog,
            this::toggleAircraftStatus);
    return new FlightAdminPanel(
        manageFlightsPanel,
        manageRoutesPanel,
        manageAircraftPanel,
        this::loadAdminFlights,
        this::loadAdminRoutes,
        this::loadAdminAircraft);
  }

  // Package C uses the same background task runner as all existing tabs.
  private ReservationsPanel createReservationsPanel(UserRole role) {
    return new ReservationsPanel(
        role,
        this::loadReservations,
        booking ->
            submit(
                homeGeneration,
                false,
                () ->
                    new BookingHistory(
                        reservations.history(booking.id()), payments.payments(booking.id())),
                history ->
                    reservationsPanel.showHistory(booking, history.revisions(), history.payments()),
                this::reservationFailure),
        booking ->
            submit(
                homeGeneration,
                true,
                () -> reservations.cancel(booking.id(), booking.revision()),
                updated -> {
                  reservationsPanel.setStatus("Booking cancelled.");
                  SwingUtilities.invokeLater(this::loadReservations);
                },
                this::reservationFailure),
        this::chooseModification,
        this::payBooking);
  }

  private record BookingHistory(
      List<ReservationRevision> revisions, List<PaymentRecord> payments) {}

  private void payBooking(Reservation booking) {
    long generation = homeGeneration;
    PaymentDialog.show(this, booking)
        .ifPresent(
            card ->
                submit(
                    generation,
                    true,
                    () -> payments.pay(booking.id(), booking.revision(), card),
                    receipt -> {
                      JTextArea text =
                          new JTextArea(
                              receipt.message()
                                  + "\n\n"
                                  + ReservationsPanel.confirmation(receipt.reservation()));
                      text.setEditable(false);
                      JOptionPane.showMessageDialog(
                          this,
                          text,
                          receipt.approved() ? "Payment approved" : "Payment declined",
                          receipt.approved()
                              ? JOptionPane.INFORMATION_MESSAGE
                              : JOptionPane.WARNING_MESSAGE);
                      SwingUtilities.invokeLater(this::loadReservations);
                    },
                    this::reservationFailure));
  }

  private void createBooking(FlightSummary flight) {
    long generation = homeGeneration;
    BookingDialog.show(this, List.of(flight), null)
        .ifPresent(
            selection ->
                submit(
                    generation,
                    true,
                    () -> reservations.create(selection.flight(), selection.passengers()),
                    booking -> {
                      JTextArea receipt = new JTextArea(ReservationsPanel.confirmation(booking));
                      receipt.setEditable(false);
                      JOptionPane.showMessageDialog(
                          this, receipt, "Booking created", JOptionPane.INFORMATION_MESSAGE);
                      SwingUtilities.invokeLater(this::loadFlights);
                    },
                    failure -> flightsPanel.setStatus(AccessErrorMessages.forFailure(failure))));
  }

  private void chooseModification(Reservation booking) {
    long generation = homeGeneration;
    submit(
        generation,
        false,
        reservations::replacementFlights,
        options ->
            SwingUtilities.invokeLater(
                () -> {
                  if (reservationsPanel == null || generation != session.generation()) return;
                  BookingDialog.show(this, options, booking)
                      .ifPresent(
                          selection ->
                              submit(
                                  generation,
                                  true,
                                  () ->
                                      reservations.modify(
                                          booking.id(),
                                          booking.revision(),
                                          selection.flight(),
                                          selection.passengers()),
                                  updated -> {
                                    reservationsPanel.setStatus("Booking updated.");
                                    SwingUtilities.invokeLater(this::loadReservations);
                                  },
                                  this::reservationFailure));
                }),
        this::reservationFailure);
  }

  private void loadReservations() {
    if (reservationsPanel == null) return;
    submit(
        homeGeneration,
        false,
        reservations::list,
        reservationsPanel::showReservations,
        this::reservationFailure);
  }

  private void reservationFailure(Throwable failure) {
    if (reservationsPanel != null)
      reservationsPanel.setStatus(AccessErrorMessages.forFailure(failure));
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

  private void loadFlights() {
    if (flightsPanel == null) {
      return;
    }
    searchFlights(flightsPanel.activeCriteria(), flightsPanel.selectedSortStrategy());
  }

  private void searchFlights(FlightSearchCriteria criteria, FlightSortStrategy sortStrategy) {
    if (flightsPanel == null) {
      return;
    }
    FlightSearchCriteria requested = Objects.requireNonNull(criteria, "criteria");
    FlightSortStrategy strategy = Objects.requireNonNull(sortStrategy, "sortStrategy");
    submit(
        homeGeneration,
        false,
        () -> flights.searchFlights(requested, strategy),
        results -> flightsPanel.showFlights(results, !requested.isEmpty()),
        failure -> flightsPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadFlightDetails(long flightId) {
    if (flightsPanel == null) {
      return;
    }
    submit(
        homeGeneration,
        false,
        () -> flights.getFlightDetails(flightId),
        details ->
            details.ifPresentOrElse(
                flightsPanel::showFlightDetails, flightsPanel::showFlightUnavailable),
        failure -> flightsPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadSchedules() {
    if (schedulesPanel == null) {
      return;
    }
    searchSchedules(schedulesPanel.activeCriteria(), schedulesPanel.selectedStatus());
  }

  private void searchSchedules(FlightSearchCriteria criteria, FlightScheduleStatus statusFilter) {
    if (schedulesPanel == null) {
      return;
    }
    FlightSearchCriteria requested = Objects.requireNonNull(criteria, "criteria");
    boolean filtered = !requested.isEmpty() || statusFilter != null;
    submit(
        homeGeneration,
        false,
        () -> flights.viewFlightSchedules(requested, statusFilter),
        results -> schedulesPanel.showSchedules(results, filtered),
        failure -> schedulesPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadAdminFlights() {
    if (manageFlightsPanel == null) {
      return;
    }
    submit(
        homeGeneration,
        false,
        flightAdmin::listAllFlights,
        manageFlightsPanel::showFlights,
        failure -> manageFlightsPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void openAddFlightDialog() {
    if (manageFlightsPanel == null) {
      return;
    }
    long generation = homeGeneration;
    submit(
        generation,
        false,
        flightAdmin::loadCreateOptions,
        referenceData ->
            SwingUtilities.invokeLater(
                () -> {
                  if (manageFlightsPanel == null || generation != session.generation()) {
                    return;
                  }
                  if (referenceData.activeAirlines().isEmpty()
                      || referenceData.activeRoutes().isEmpty()
                      || referenceData.activeAircraft().isEmpty()) {
                    manageFlightsPanel.setStatus(
                        "An active airline, route, and aircraft are required before adding a flight.");
                    return;
                  }
                  AddFlightDialog.show(this, referenceData)
                      .ifPresent(
                          command ->
                              submit(
                                  generation,
                                  true,
                                  () -> flightAdmin.createFlight(command),
                                  created -> {
                                    manageFlightsPanel.setStatus(
                                        "Flight " + created.summary().flightNumber() + " created.");
                                    SwingUtilities.invokeLater(this::loadAdminFlights);
                                  },
                                  failure ->
                                      manageFlightsPanel.setStatus(
                                          AccessErrorMessages.forFailure(failure))));
                }),
        failure -> manageFlightsPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void openEditFlightDialog(long flightId) {
    if (manageFlightsPanel == null) {
      return;
    }
    long generation = homeGeneration;
    submit(
        generation,
        false,
        () -> flightAdmin.loadFlightForEdit(flightId),
        maybeEditData ->
            SwingUtilities.invokeLater(
                () -> {
                  if (manageFlightsPanel == null || generation != session.generation()) {
                    return;
                  }
                  if (maybeEditData.isEmpty()) {
                    manageFlightsPanel.setStatus(
                        "Selected flight is no longer available. Refresh the list.");
                    return;
                  }
                  EditFlightDialog.show(this, maybeEditData.orElseThrow())
                      .ifPresent(
                          command ->
                              submit(
                                  generation,
                                  true,
                                  () -> flightAdmin.updateFlight(command),
                                  updated -> {
                                    manageFlightsPanel.setStatus(
                                        "Flight " + updated.summary().flightNumber() + " updated.");
                                    SwingUtilities.invokeLater(this::loadAdminFlights);
                                  },
                                  failure ->
                                      manageFlightsPanel.setStatus(
                                          AccessErrorMessages.forFailure(failure))));
                }),
        failure -> manageFlightsPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void confirmRemoveFlight(FlightDetails flight) {
    if (manageFlightsPanel == null) {
      return;
    }
    FlightSummary summary = flight.summary();
    int choice =
        JOptionPane.showConfirmDialog(
            this,
            "Remove outdated flight "
                + summary.flightNumber()
                + " ("
                + summary.originCode()
                + " -> "
                + summary.destinationCode()
                + ")?\nThis action cannot be undone.",
            "Remove outdated flight",
            JOptionPane.YES_NO_OPTION,
            JOptionPane.WARNING_MESSAGE);
    if (choice != JOptionPane.YES_OPTION) {
      return;
    }
    submit(
        homeGeneration,
        true,
        () -> flightAdmin.removeOutdatedFlight(summary.flightId()),
        removed -> {
          manageFlightsPanel.setStatus("Flight " + removed.summary().flightNumber() + " removed.");
          SwingUtilities.invokeLater(this::loadAdminFlights);
        },
        failure -> manageFlightsPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadAdminRoutes() {
    if (manageRoutesPanel == null) {
      return;
    }
    submit(
        homeGeneration,
        false,
        flightAdmin::listAllRoutes,
        manageRoutesPanel::showRoutes,
        failure -> manageRoutesPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void openAddRouteDialog() {
    if (manageRoutesPanel == null) {
      return;
    }
    long generation = homeGeneration;
    submit(
        generation,
        false,
        flightAdmin::listAirports,
        airports ->
            SwingUtilities.invokeLater(
                () -> {
                  if (manageRoutesPanel == null || generation != session.generation()) {
                    return;
                  }
                  if (airports.size() < 2) {
                    manageRoutesPanel.setStatus(
                        "At least two airports are required to add a route.");
                    return;
                  }
                  RouteDialog.showCreate(this, airports)
                      .ifPresent(
                          command ->
                              submit(
                                  generation,
                                  true,
                                  () -> flightAdmin.createRoute(command),
                                  created -> {
                                    manageRoutesPanel.setStatus(
                                        "Route "
                                            + created.originCode()
                                            + " -> "
                                            + created.destinationCode()
                                            + " created.");
                                    SwingUtilities.invokeLater(this::loadAdminRoutes);
                                  },
                                  failure ->
                                      manageRoutesPanel.setStatus(
                                          AccessErrorMessages.forFailure(failure))));
                }),
        failure -> manageRoutesPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void openEditRouteDialog(RouteOption route) {
    if (manageRoutesPanel == null) {
      return;
    }
    long generation = homeGeneration;
    RouteDialog.showEditDistance(this, route)
        .ifPresent(
            command ->
                submit(
                    generation,
                    true,
                    () -> flightAdmin.updateRoute(command),
                    updated -> {
                      manageRoutesPanel.setStatus(
                          "Route "
                              + updated.originCode()
                              + " -> "
                              + updated.destinationCode()
                              + " updated.");
                      SwingUtilities.invokeLater(this::loadAdminRoutes);
                    },
                    failure ->
                        manageRoutesPanel.setStatus(AccessErrorMessages.forFailure(failure))));
  }

  private void toggleRouteStatus(RouteOption route) {
    if (manageRoutesPanel == null) {
      return;
    }
    boolean nextActive = !route.active();
    if (!nextActive) {
      int choice =
          JOptionPane.showConfirmDialog(
              this,
              "Retire route "
                  + route.originCode()
                  + " -> "
                  + route.destinationCode()
                  + "?\nNew flights will not be able to use it until reactivated. Existing flights are unaffected.",
              "Retire route",
              JOptionPane.YES_NO_OPTION,
              JOptionPane.WARNING_MESSAGE);
      if (choice != JOptionPane.YES_OPTION) {
        return;
      }
    }
    submit(
        homeGeneration,
        true,
        () ->
            flightAdmin.updateRoute(
                new RouteUpdateCommand(route.routeId(), route.distanceMeters(), nextActive)),
        updated -> {
          manageRoutesPanel.setStatus(
              "Route "
                  + updated.originCode()
                  + " -> "
                  + updated.destinationCode()
                  + (updated.active() ? " reactivated." : " retired."));
          SwingUtilities.invokeLater(this::loadAdminRoutes);
        },
        failure -> manageRoutesPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void loadAdminAircraft() {
    if (manageAircraftPanel == null) {
      return;
    }
    submit(
        homeGeneration,
        false,
        flightAdmin::listAllAircraft,
        manageAircraftPanel::showAircraft,
        failure -> manageAircraftPanel.setStatus(AccessErrorMessages.forFailure(failure)));
  }

  private void openAddAircraftDialog() {
    if (manageAircraftPanel == null) {
      return;
    }
    long generation = homeGeneration;
    AircraftDialog.showCreate(this)
        .ifPresent(
            command ->
                submit(
                    generation,
                    true,
                    () -> flightAdmin.createAircraft(command),
                    created -> {
                      manageAircraftPanel.setStatus("Aircraft " + created.model() + " added.");
                      SwingUtilities.invokeLater(this::loadAdminAircraft);
                    },
                    failure ->
                        manageAircraftPanel.setStatus(AccessErrorMessages.forFailure(failure))));
  }

  private void openEditAircraftDialog(AircraftOption aircraft) {
    if (manageAircraftPanel == null) {
      return;
    }
    long generation = homeGeneration;
    AircraftDialog.showEdit(this, aircraft)
        .ifPresent(
            command ->
                submit(
                    generation,
                    true,
                    () -> flightAdmin.updateAircraft(command),
                    updated -> {
                      manageAircraftPanel.setStatus("Aircraft " + updated.model() + " updated.");
                      SwingUtilities.invokeLater(this::loadAdminAircraft);
                    },
                    failure ->
                        manageAircraftPanel.setStatus(AccessErrorMessages.forFailure(failure))));
  }

  private void toggleAircraftStatus(AircraftOption aircraft) {
    if (manageAircraftPanel == null) {
      return;
    }
    boolean nextActive = !aircraft.active();
    if (!nextActive) {
      String label =
          aircraft.registrationCode() == null
              ? aircraft.model()
              : aircraft.model() + " (" + aircraft.registrationCode() + ")";
      int choice =
          JOptionPane.showConfirmDialog(
              this,
              "Retire aircraft "
                  + label
                  + "?\nNew flights will not be able to use it until reactivated. Existing flights are unaffected.",
              "Retire aircraft",
              JOptionPane.YES_NO_OPTION,
              JOptionPane.WARNING_MESSAGE);
      if (choice != JOptionPane.YES_OPTION) {
        return;
      }
    }
    submit(
        homeGeneration,
        true,
        () ->
            flightAdmin.updateAircraft(
                new AircraftUpdateCommand(
                    aircraft.aircraftId(),
                    aircraft.model(),
                    aircraft.registrationCode(),
                    aircraft.capacity(),
                    nextActive)),
        updated -> {
          manageAircraftPanel.setStatus(
              "Aircraft " + updated.model() + (updated.active() ? " reactivated." : " retired."));
          SwingUtilities.invokeLater(this::loadAdminAircraft);
        },
        failure -> manageAircraftPanel.setStatus(AccessErrorMessages.forFailure(failure)));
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
    if (logoutDraining
        || !AccessNavigation.canLogout(session.principal().orElse(null), tasks.mutationRunning())) {
      return;
    }
    logoutDraining = true;
    promotionController.suspendPresentation();
    authentication.logout();
    registrationPanel.clearSecrets();
    logout.setEnabled(false);
    if (tabs != null) {
      tabs.setEnabled(false);
    }
    globalStatus.setText("Finishing saved promotion updates...");
    Thread.ofPlatform()
        .name("package-a-logout-drain")
        .start(
            () -> {
              AccessLifecycleCoordinator.LogoutResult drain =
                  lifecycle.drainForLogout(Duration.ofSeconds(5));
              SwingUtilities.invokeLater(
                  () -> {
                    logoutDraining = false;
                    showLogin(null);
                    if (!drain.accessIdle()
                        || drain.receiptFailure() != null
                        || drain.receiptDrain() != null
                            && (drain.receiptDrain().failed() > 0
                                || drain.receiptDrain().timedOut())) {
                      globalStatus.setText(
                          "Some promotion display updates remain unsaved and may be shown again.");
                    } else {
                      globalStatus.setText(" ");
                    }
                  });
            });
  }

  private void updateBusyState(AccessTasks.State state) {
    boolean receiptBusy = receiptState.waiting() > 0 || receiptState.inFlight() > 0;
    boolean busy = state.busy() || receiptBusy;
    loginPanel.setBusy(busy);
    registrationPanel.setBusy(busy);
    if (myProfilePanel != null) {
      myProfilePanel.setBusy(busy);
    }
    if (flightsPanel != null) {
      flightsPanel.setBusy(busy);
    }
    if (schedulesPanel != null) {
      schedulesPanel.setBusy(busy);
    }
    if (reservationsPanel != null) {
      reservationsPanel.setBusy(busy);
    }
    if (customersPanel != null) {
      customersPanel.setBusy(busy);
    }
    if (flightAdminPanel != null) {
      flightAdminPanel.setBusy(busy);
    }
    if (manageUsersPanel != null) {
      manageUsersPanel.setBusy(busy);
    }
    if (tabs != null) {
      tabs.setEnabled(!busy && !logoutDraining && !shuttingDown);
    }
    logout.setEnabled(
        !logoutDraining
            && !shuttingDown
            && AccessNavigation.canLogout(
                session.principal().orElse(null), state.mutationRunning() || receiptBusy));
  }

  private void updateReceiptState(PromotionDeliveryQueue.ReceiptState state) {
    receiptState = state;
    updateBusyState(accessTaskState);
  }

  private void removeHome() {
    if (homePanel != null) {
      promotionController.suspendPresentation();
      cards.remove(homePanel);
      homePanel = null;
      tabs = null;
      myProfilePanel = null;
      flightsPanel = null;
      schedulesPanel = null;
      reservationsPanel = null;
      customersPanel = null;
      flightAdminPanel = null;
      manageFlightsPanel = null;
      manageRoutesPanel = null;
      manageAircraftPanel = null;
      manageUsersPanel = null;
    }
  }

  private void beginShutdown() {
    if (shuttingDown) {
      return;
    }
    shuttingDown = true;
    promotionMonthTimer.stop();
    promotionController.suspendPresentation();
    authentication.logout();
    registrationPanel.clearForm();
    logout.setEnabled(false);
    if (tabs != null) {
      tabs.setEnabled(false);
    }
    globalStatus.setText("Closing the application safely...");
    Thread.ofPlatform()
        .name("package-a-access-shutdown")
        .start(
            () -> {
              try {
                ApplicationShutdownCoordinator.ShutdownResult result =
                    lifecycle.shutdown(
                        Duration.ofSeconds(5),
                        message -> SwingUtilities.invokeLater(() -> globalStatus.setText(message)));
                PromotionDeliveryQueue.FlushResult receiptDrain = result.receiptDrain();
                if (!result.accessIdleBeforeDeadline()
                    || result.receiptFailure() != null
                    || receiptDrain != null
                        && (receiptDrain.failed() > 0 || receiptDrain.outstanding() > 0)) {
                  LOGGER.log(
                      Level.WARNING,
                      "Application closed with unsaved promotion receipts or timed-out work");
                }
              } catch (RuntimeException exception) {
                LOGGER.log(
                    Level.WARNING,
                    "Application shutdown failed: {0}",
                    exception.getClass().getSimpleName());
              }
              SwingUtilities.invokeLater(this::dispose);
            });
  }
}
