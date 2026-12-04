package business.interfaces.flight;

public interface FlightRepositoryScope {
  FlightQueryRepository flights();

  FlightAdminRepository admin();
}
