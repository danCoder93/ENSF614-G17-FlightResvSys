package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite month/customer key for one persisted promotion delivery. */
@Embeddable
public class CustomerPromotionDisplayReceiptId implements Serializable {
  @Column(name = "month_start", nullable = false, length = 10, columnDefinition = "TEXT")
  private String monthStart;

  @Column(name = "customer_id", nullable = false, columnDefinition = "INTEGER")
  private Long customerId;

  protected CustomerPromotionDisplayReceiptId() {}

  public CustomerPromotionDisplayReceiptId(String monthStart, long customerId) {
    this.monthStart = Objects.requireNonNull(monthStart, "monthStart");
    if (customerId <= 0) {
      throw new IllegalArgumentException("customerId must be positive");
    }
    this.customerId = customerId;
  }

  public String getMonthStart() {
    return monthStart;
  }

  public Long getCustomerId() {
    return customerId;
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof CustomerPromotionDisplayReceiptId that)) {
      return false;
    }
    return Objects.equals(monthStart, that.monthStart)
        && Objects.equals(customerId, that.customerId);
  }

  @Override
  public int hashCode() {
    return Objects.hash(monthStart, customerId);
  }
}
