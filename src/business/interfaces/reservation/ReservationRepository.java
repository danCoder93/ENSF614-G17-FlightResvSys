package business.interfaces.reservation;

import business.domain.flight.FlightSummary;
import business.domain.reservation.Reservation;
import business.domain.reservation.ReservationRevision;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Feature port: all calls in one use case share the same transaction. */
public interface ReservationRepository {
  List<Reservation> findAll();

  List<Reservation> findByOwner(long accountId);

  Optional<Reservation> find(long id);

  List<ReservationRevision> history(long id);

  List<FlightSummary> scheduledFlights();

  Reservation create(
      long accountId,
      long flightId,
      int passengers,
      long totalMinor,
      String currency,
      String code,
      String requestKey,
      Instant now);

  Reservation cancel(long id, long actorId, Instant now);

  Reservation modify(
      long id,
      long actorId,
      long flightId,
      int passengers,
      long totalMinor,
      String currency,
      Instant now);
}
