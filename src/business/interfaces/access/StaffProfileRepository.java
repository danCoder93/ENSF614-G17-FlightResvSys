package business.interfaces.access;

import business.domain.account.StaffProfile;
import java.util.Optional;

public interface StaffProfileRepository {
  Optional<StaffProfile> findByAccountId(long accountId);

  StaffProfile insert(long accountId, String employeeNumber);
}
