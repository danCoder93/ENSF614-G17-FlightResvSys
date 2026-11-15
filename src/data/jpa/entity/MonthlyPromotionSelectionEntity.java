package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Objects;

/** Stores the single promotion selected for a database and calendar month. */
@Entity
@Table(name = "monthly_promotion_selection")
public class MonthlyPromotionSelectionEntity {
  @Id
  @Column(name = "month_start", nullable = false, length = 10, columnDefinition = "TEXT")
  private String monthStart;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "promotion_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_monthly_selection_promotion"))
  private PromotionEntity promotion;

  @Column(name = "selected_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant selectedAtUtc;

  protected MonthlyPromotionSelectionEntity() {}

  public MonthlyPromotionSelectionEntity(
      YearMonth month, PromotionEntity promotion, Instant selectedAtUtc) {
    this.monthStart = data.jpa.YearMonthKey.format(Objects.requireNonNull(month, "month"));
    this.promotion = Objects.requireNonNull(promotion, "promotion");
    this.selectedAtUtc = Objects.requireNonNull(selectedAtUtc, "selectedAtUtc");
  }

  public YearMonth getMonth() {
    return data.jpa.YearMonthKey.parse(monthStart);
  }

  public String getMonthStartKey() {
    return monthStart;
  }

  public PromotionEntity getPromotion() {
    return promotion;
  }

  public Instant getSelectedAtUtc() {
    return selectedAtUtc;
  }
}
