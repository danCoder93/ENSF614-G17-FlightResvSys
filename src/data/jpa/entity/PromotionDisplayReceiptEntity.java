package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Objects;

/** Acknowledges display independently of the month's selected promotion. */
@Entity
@Table(name = "promotion_display_receipt")
public class PromotionDisplayReceiptEntity {
  @Id
  @Column(name = "month_start", nullable = false, length = 10, columnDefinition = "TEXT")
  private String monthStart;

  @MapsId
  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "month_start",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_display_receipt_selection"))
  private MonthlyPromotionSelectionEntity selection;

  @Column(name = "acknowledged_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant acknowledgedAtUtc;

  protected PromotionDisplayReceiptEntity() {}

  public PromotionDisplayReceiptEntity(
      MonthlyPromotionSelectionEntity selection, Instant acknowledgedAtUtc) {
    this.selection = Objects.requireNonNull(selection, "selection");
    this.monthStart = selection.getMonthStartKey();
    this.acknowledgedAtUtc = Objects.requireNonNull(acknowledgedAtUtc, "acknowledgedAtUtc");
  }

  public YearMonth getMonth() {
    return data.jpa.YearMonthKey.parse(monthStart);
  }

  public MonthlyPromotionSelectionEntity getSelection() {
    return selection;
  }

  public Instant getAcknowledgedAtUtc() {
    return acknowledgedAtUtc;
  }
}
