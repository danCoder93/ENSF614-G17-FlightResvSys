package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/** JPA mapping of a customer/month promotion display receipt. */
@Entity
@Table(name = "customer_promotion_display_receipt")
public class CustomerPromotionDisplayReceiptEntity {
  @EmbeddedId private CustomerPromotionDisplayReceiptId id;

  @Column(name = "displayed_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant displayedAtUtc;

  protected CustomerPromotionDisplayReceiptEntity() {}

  public CustomerPromotionDisplayReceiptEntity(
      CustomerPromotionDisplayReceiptId id, Instant displayedAtUtc) {
    this.id = Objects.requireNonNull(id, "id");
    this.displayedAtUtc = Objects.requireNonNull(displayedAtUtc, "displayedAtUtc");
  }

  public CustomerPromotionDisplayReceiptId getId() {
    return id;
  }

  public Instant getDisplayedAtUtc() {
    return displayedAtUtc;
  }
}
