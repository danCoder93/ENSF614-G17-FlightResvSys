package data.jpa.promotion;

import business.domain.promotion.Promotion;
import business.interfaces.promotion.PromotionRepository;
import data.jpa.entity.PromotionEntity;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** Reads eligible promotion content from the transaction-scoped EntityManager. */
public final class JpaPromotionRepository implements PromotionRepository {
  private final EntityManager entityManager;

  public JpaPromotionRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public List<Promotion> findEligible(LocalDate date) {
    Objects.requireNonNull(date, "date");
    return entityManager
        .createQuery(
            "select promotion from PromotionEntity promotion "
                + "where promotion.active = true "
                + "and (promotion.activeFrom is null or promotion.activeFrom <= :date) "
                + "and (promotion.activeUntil is null or promotion.activeUntil >= :date) "
                + "order by promotion.promotionId",
            PromotionEntity.class)
        .setParameter("date", date)
        .getResultList()
        .stream()
        .map(JpaPromotionRepository::toDomain)
        .toList();
  }

  static Promotion toDomain(PromotionEntity entity) {
    return new Promotion(
        entity.getPromotionId(),
        entity.getTitle(),
        entity.getMessage(),
        entity.getActiveFrom(),
        entity.getActiveUntil(),
        Boolean.TRUE.equals(entity.isActive()),
        entity.getCouponCode(),
        entity.getDiscountPercent(),
        entity.getDestinationAirport() == null
            ? null
            : entity.getDestinationAirport().getAirportCode());
  }
}
