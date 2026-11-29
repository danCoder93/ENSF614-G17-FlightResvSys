package data.jpa.promotion;

import business.domain.promotion.PromotionDelivery;
import business.interfaces.promotion.PromotionDisplayReceiptRepository;
import data.jpa.InstantUtcMillisConverter;
import data.jpa.YearMonthKey;
import data.jpa.entity.CustomerPromotionDisplayReceiptEntity;
import data.jpa.entity.CustomerPromotionDisplayReceiptId;
import jakarta.persistence.EntityManager;
import java.time.YearMonth;
import java.util.Objects;

/** Persists actual display events with a narrow idempotency conflict target. */
public final class JpaPromotionDisplayReceiptRepository
    implements PromotionDisplayReceiptRepository {
  private static final String INSERT_IDEMPOTENT_SQL =
      "INSERT INTO customer_promotion_display_receipt(month_start, customer_id, displayed_at_utc) "
          + "VALUES (:monthStart, :customerId, :displayedAtUtc) "
          + "ON CONFLICT(month_start, customer_id) DO NOTHING";

  private final EntityManager entityManager;
  private final InstantUtcMillisConverter instantConverter = new InstantUtcMillisConverter();

  public JpaPromotionDisplayReceiptRepository(EntityManager entityManager) {
    this.entityManager = Objects.requireNonNull(entityManager, "entityManager");
  }

  @Override
  public boolean exists(long customerId, YearMonth month) {
    CustomerPromotionDisplayReceiptId id = id(customerId, month);
    return entityManager.find(CustomerPromotionDisplayReceiptEntity.class, id) != null;
  }

  @Override
  public void insert(PromotionDelivery delivery) {
    Objects.requireNonNull(delivery, "delivery");
    entityManager
        .createNativeQuery(INSERT_IDEMPOTENT_SQL)
        .setParameter("monthStart", YearMonthKey.format(delivery.month()))
        .setParameter("customerId", delivery.customerId())
        .setParameter(
            "displayedAtUtc", instantConverter.convertToDatabaseColumn(delivery.displayedAtUtc()))
        .executeUpdate();
  }

  private static CustomerPromotionDisplayReceiptId id(long customerId, YearMonth month) {
    return new CustomerPromotionDisplayReceiptId(
        YearMonthKey.format(Objects.requireNonNull(month, "month")), customerId);
  }
}
