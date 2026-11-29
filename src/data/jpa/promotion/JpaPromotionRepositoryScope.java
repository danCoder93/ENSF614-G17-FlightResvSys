package data.jpa.promotion;

import business.interfaces.access.CustomerProfileRepository;
import business.interfaces.promotion.MonthlyPromotionSelectionRepository;
import business.interfaces.promotion.PromotionDisplayReceiptRepository;
import business.interfaces.promotion.PromotionRepository;
import business.interfaces.promotion.PromotionRepositoryScope;
import data.jpa.access.JpaCustomerProfileRepository;
import jakarta.persistence.EntityManager;
import java.util.Objects;

/** Creates promotion and customer repositories that share one operation-scoped EntityManager. */
public final class JpaPromotionRepositoryScope implements PromotionRepositoryScope {
  private final PromotionRepository promotions;
  private final MonthlyPromotionSelectionRepository selections;
  private final PromotionDisplayReceiptRepository receipts;
  private final CustomerProfileRepository customers;

  public JpaPromotionRepositoryScope(EntityManager entityManager) {
    Objects.requireNonNull(entityManager, "entityManager");
    promotions = new JpaPromotionRepository(entityManager);
    selections = new JpaMonthlyPromotionSelectionRepository(entityManager);
    receipts = new JpaPromotionDisplayReceiptRepository(entityManager);
    customers = new JpaCustomerProfileRepository(entityManager);
  }

  @Override
  public PromotionRepository promotions() {
    return promotions;
  }

  @Override
  public MonthlyPromotionSelectionRepository selections() {
    return selections;
  }

  @Override
  public PromotionDisplayReceiptRepository receipts() {
    return receipts;
  }

  @Override
  public CustomerProfileRepository customers() {
    return customers;
  }
}
