package business.domain.flight;

/** Pure domain lifecycle states of a flight occurrence. */
public enum FlightScheduleStatus {
  SCHEDULED,
  CANCELLED,
  DEPARTED,
  COMPLETED
}
