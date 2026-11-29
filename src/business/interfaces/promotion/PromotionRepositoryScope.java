package business.interfaces.promotion;

import business.interfaces.access.CustomerProfileRepository;

/** Repositories participating in one promotion use-case transaction. */
public interface PromotionRepositoryScope {
  PromotionRepository promotions();

  MonthlyPromotionSelectionRepository selections();

  PromotionDisplayReceiptRepository receipts();

  CustomerProfileRepository customers();
}
