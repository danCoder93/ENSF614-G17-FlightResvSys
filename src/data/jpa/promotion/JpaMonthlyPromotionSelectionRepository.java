package data.jpa.promotion;

import business.domain.promotion.MonthlyPromotionSelection;
import business.interfaces.promotion.MonthlyPromotionSelectionRepository;
import data.jpa.YearMonthKey;
import data.jpa.entity.MonthlyPromotionSelectionEntity;
import data.jpa.entity.PromotionEntity;
import jakarta.persistence.EntityManager;
import java.time.YearMonth;
import java.util.Objects;
import java.util.Optional;

/** Reads and inserts the one immutable promotion selection per database month. */
public final class JpaMonthlyPromotionSelectionRepository
    implements MonthlyPromotionSelectionRepository {
  private final EntityManager entityManager;

  public JpaMonthlyPromotionSelectionRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public Optional<MonthlyPromotionSelection> find(YearMonth month) {
    String monthStart = YearMonthKey.format(Objects.requireNonNull(month, "month"));
    return Optional.ofNullable(
            entityManager.find(MonthlyPromotionSelectionEntity.class, monthStart))
        .map(
            entity ->
                new MonthlyPromotionSelection(
                    entity.getMonth(),
                    JpaPromotionRepository.toDomain(entity.getPromotion()),
                    entity.getSelectedAtUtc()));
  }

  @Override
  public void insert(MonthlyPromotionSelection selection) {
    Objects.requireNonNull(selection, "selection");
    PromotionEntity promotion =
        entityManager.find(PromotionEntity.class, selection.promotion().promotionId());
    if (promotion == null) {
      throw new IllegalStateException("The selected promotion no longer exists");
    }
    entityManager.persist(
        new MonthlyPromotionSelectionEntity(
            selection.month(), promotion, selection.selectedAtUtc()));
    entityManager.flush();
  }
}
