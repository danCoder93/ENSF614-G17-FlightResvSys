package business.interfaces.access;

import business.domain.customer.CustomerProfile;
import business.domain.customer.PersonalDetails;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CustomerProfileRepository {
  Optional<CustomerProfile> findById(long customerId);

  Optional<CustomerProfile> findByAccountId(long accountId);

  List<CustomerProfile> list();

  CustomerProfile insert(long accountId, PersonalDetails details, Instant now);

  CustomerProfile update(long customerId, long expectedVersion, PersonalDetails details);
}
