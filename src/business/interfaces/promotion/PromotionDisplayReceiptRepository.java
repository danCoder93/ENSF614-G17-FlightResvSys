package business.interfaces.promotion;

import business.domain.promotion.PromotionDelivery;
import java.time.YearMonth;

public interface PromotionDisplayReceiptRepository {
  boolean exists(long customerId, YearMonth month);

  void insert(PromotionDelivery delivery);
}
