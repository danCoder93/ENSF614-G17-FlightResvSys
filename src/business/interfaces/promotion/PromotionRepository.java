package business.interfaces.promotion;

import business.domain.promotion.Promotion;
import java.time.LocalDate;
import java.util.List;

public interface PromotionRepository {
  List<Promotion> findEligible(LocalDate date);
}
