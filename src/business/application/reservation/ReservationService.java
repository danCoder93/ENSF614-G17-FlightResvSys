package business.application.reservation;

import business.domain.access.AccessFailure;
import business.domain.access.AuthenticatedPrincipal;
import business.domain.access.AuthorizationPolicy;
import business.domain.access.Permission;
import business.domain.account.UserRole;
import business.domain.flight.FlightSummary;
import business.domain.reservation.Reservation;
import business.domain.reservation.ReservationRevision;
import business.interfaces.access.CurrentSession;
import business.interfaces.persistence.TransactionBoundary;
import business.interfaces.reservation.ReservationRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Booking controller: checks role, ownership, lifecycle, price and capacity before writing. */
public final class ReservationService {
  private final TransactionBoundary<ReservationRepository> transactions;
  private final CurrentSession session;
  private final AuthorizationPolicy authorization;
  private final Clock clock;

  public ReservationService(
      TransactionBoundary<ReservationRepository> transactions,
      CurrentSession session,
      AuthorizationPolicy authorization,
      Clock clock) {
    this.transactions = Objects.requireNonNull(transactions);
    this.session = Objects.requireNonNull(session);
    this.authorization = Objects.requireNonNull(authorization);
    this.clock = Objects.requireNonNull(clock);
  }

  public List<Reservation> list() {
    var principal = viewer();
    return transactions.execute(
        repo ->
            principal.role() == UserRole.CUSTOMER
                ? repo.findByOwner(principal.accountId())
                : repo.findAll());
  }

  public List<ReservationRevision> history(long id) {
    var principal = viewer();
    return transactions.execute(
        repo -> {
          var booking = find(repo, id);
          if (principal.role() == UserRole.CUSTOMER) {
            authorization.requireOwnerAndPermission(
                principal, booking.ownerAccountId(), Permission.VIEW_OWN_RESERVATIONS);
          }
          return repo.history(id);
        });
  }

  public List<FlightSummary> replacementFlights() {
    requireRole(UserRole.FLIGHT_AGENT, Permission.MODIFY_CUSTOMER_RESERVATION);
    Instant now = clock.instant();
    return transactions.execute(
        repo ->
            repo.scheduledFlights().stream()
                .filter(flight -> flight.departureAtUtc().isAfter(now))
                .toList());
  }

  public Reservation create(FlightSummary quotedFlight, int passengers) {
    var principal = requireRole(UserRole.CUSTOMER, Permission.CREATE_OWN_RESERVATION);
    Instant now = clock.instant();
    return transactions.execute(
        repo -> {
          var flight = availableFlight(repo, quotedFlight.flightId(), now);
          checkQuote(quotedFlight, flight);
          long total = price(flight, passengers, flight.availableSeats());
          // Pending payment reserves seats. Package D is responsible for confirming payment.
          return repo.create(
              principal.accountId(),
              flight.flightId(),
              passengers,
              total,
              flight.fareCurrency(),
              "FR-"
                  + UUID.randomUUID()
                      .toString()
                      .replace("-", "")
                      .substring(0, 16)
                      .toUpperCase(java.util.Locale.ROOT),
              UUID.randomUUID().toString(),
              now);
        });
  }

  public Reservation cancel(long id, int expectedRevision) {
    var principal = requireRole(UserRole.CUSTOMER, Permission.CANCEL_OWN_RESERVATION);
    Instant now = clock.instant();
    return transactions.execute(
        repo -> {
          var booking = find(repo, id);
          authorization.requireOwnerAndPermission(
              principal, booking.ownerAccountId(), Permission.CANCEL_OWN_RESERVATION);
          checkEditable(booking, expectedRevision, now);
          return repo.cancel(id, principal.accountId(), now);
        });
  }

  public Reservation modify(
      long id, int expectedRevision, FlightSummary quotedFlight, int passengers) {
    var principal = requireRole(UserRole.FLIGHT_AGENT, Permission.MODIFY_CUSTOMER_RESERVATION);
    Instant now = clock.instant();
    return transactions.execute(
        repo -> {
          var booking = find(repo, id);
          checkEditable(booking, expectedRevision, now);
          var flight = availableFlight(repo, quotedFlight.flightId(), now);
          checkQuote(quotedFlight, flight);
          if (booking.flightId() == flight.flightId() && booking.passengers() == passengers) {
            throw invalid("Choose a different flight or passenger count.");
          }
          // The existing reservation already occupies seats when changing its own flight.
          long seats =
              flight.availableSeats()
                  + (booking.flightId() == flight.flightId() ? (long) booking.passengers() : 0L);
          long total = price(flight, passengers, seats);
          // Existing schema permits one successful payment. Do not silently invalidate that
          // payment.
          if (booking.status() == Reservation.Status.CONFIRMED
              && (total != booking.totalMinor()
                  || !flight.fareCurrency().equals(booking.currency()))) {
            throw invalid(
                "A paid booking can only be changed to the same total and currency until payment adjustments are supported.");
          }
          return repo.modify(
              id,
              principal.accountId(),
              flight.flightId(),
              passengers,
              total,
              flight.fareCurrency(),
              now);
        });
  }

  private AuthenticatedPrincipal viewer() {
    var principal = session.requirePrincipal();
    return switch (principal.role()) {
      case CUSTOMER -> requireRole(UserRole.CUSTOMER, Permission.VIEW_OWN_RESERVATIONS);
      case FLIGHT_AGENT ->
          requireRole(UserRole.FLIGHT_AGENT, Permission.VIEW_CUSTOMER_RESERVATIONS);
      default -> throw forbidden();
    };
  }

  private AuthenticatedPrincipal requireRole(UserRole role, Permission permission) {
    var principal = session.requirePrincipal();
    // Enforce the booking role at the use-case boundary as well as in the shared policy.
    if (principal.role() != role) {
      throw forbidden();
    }
    authorization.require(principal, permission);
    return principal;
  }

  private static Reservation find(ReservationRepository repo, long id) {
    return repo.find(id).orElseThrow(ReservationService::forbidden);
  }

  private static FlightSummary availableFlight(ReservationRepository repo, long id, Instant now) {
    return repo.scheduledFlights().stream()
        .filter(flight -> flight.flightId() == id && flight.departureAtUtc().isAfter(now))
        .findFirst()
        .orElseThrow(() -> invalid("This flight is no longer available."));
  }

  private static void checkQuote(FlightSummary quote, FlightSummary current) {
    if (quote.fareMinor() != current.fareMinor()
        || !quote.fareCurrency().equals(current.fareCurrency())
        || !quote.departureAtUtc().equals(current.departureAtUtc())
        || !quote.arrivalAtUtc().equals(current.arrivalAtUtc())
        || !quote.originCode().equals(current.originCode())
        || !quote.destinationCode().equals(current.destinationCode())
        || !quote.flightNumber().equals(current.flightNumber())
        || !quote.airlineCode().equals(current.airlineCode())) {
      throw new AccessFailure(AccessFailure.Code.STALE_EDIT, null, "Flight details changed.");
    }
  }

  private static long price(FlightSummary flight, int passengers, long availableSeats) {
    if (passengers <= 0 || passengers > availableSeats) {
      throw invalid("Not enough available seats for the requested passenger count.");
    }
    try {
      return Math.multiplyExact(flight.fareMinor(), passengers);
    } catch (ArithmeticException exception) {
      throw invalid("The booking total is too large.");
    }
  }

  private static void checkEditable(Reservation booking, int expectedRevision, Instant now) {
    if (booking.revision() != expectedRevision) {
      throw new AccessFailure(AccessFailure.Code.STALE_EDIT, null, "Booking changed.");
    }
    if (!booking.active() || !booking.departure().isAfter(now)) {
      throw invalid("Cancelled or departed reservations cannot be changed.");
    }
  }

  private static AccessFailure invalid(String message) {
    return new AccessFailure(AccessFailure.Code.VALIDATION, null, message);
  }

  private static AccessFailure forbidden() {
    return new AccessFailure(AccessFailure.Code.FORBIDDEN, null, "You are not allowed to do that.");
  }
}
