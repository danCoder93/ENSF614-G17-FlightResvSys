package business.interfaces.promotion;

import business.domain.promotion.MonthlyPromotionSelection;
import java.time.YearMonth;
import java.util.Optional;

public interface MonthlyPromotionSelectionRepository {
  Optional<MonthlyPromotionSelection> find(YearMonth month);

  void insert(MonthlyPromotionSelection selection);
}
