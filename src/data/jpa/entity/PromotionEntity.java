package data.jpa.entity;

import data.jpa.BooleanIntegerConverter;
import data.jpa.LocalDateIsoConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.Objects;

/** Reusable promotion content; selection and display receipts are separate records. */
@Entity
@Table(name = "promotion")
public class PromotionEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "promotion_id", nullable = false, columnDefinition = "INTEGER")
  private Long promotionId;

  @Column(name = "title", nullable = false, length = 200, columnDefinition = "TEXT")
  private String title;

  @Column(name = "message", nullable = false, length = 4000, columnDefinition = "TEXT")
  private String message;

  @Convert(converter = LocalDateIsoConverter.class)
  @Column(name = "active_from", length = 10, columnDefinition = "TEXT")
  private LocalDate activeFrom;

  @Convert(converter = LocalDateIsoConverter.class)
  @Column(name = "active_until", length = 10, columnDefinition = "TEXT")
  private LocalDate activeUntil;

  @Convert(converter = BooleanIntegerConverter.class)
  @Column(name = "active", nullable = false, columnDefinition = "INTEGER DEFAULT 1")
  private Boolean active = true;

  protected PromotionEntity() {}

  public PromotionEntity(String title, String message) {
    this.title = Objects.requireNonNull(title, "title");
    this.message = Objects.requireNonNull(message, "message");
  }

  public Long getPromotionId() {
    return promotionId;
  }

  public String getTitle() {
    return title;
  }

  public void setTitle(String title) {
    this.title = Objects.requireNonNull(title, "title");
  }

  public String getMessage() {
    return message;
  }

  public void setMessage(String message) {
    this.message = Objects.requireNonNull(message, "message");
  }

  public LocalDate getActiveFrom() {
    return activeFrom;
  }

  public void setActiveFrom(LocalDate activeFrom) {
    this.activeFrom = activeFrom;
  }

  public LocalDate getActiveUntil() {
    return activeUntil;
  }

  public void setActiveUntil(LocalDate activeUntil) {
    this.activeUntil = activeUntil;
  }

  public Boolean isActive() {
    return active;
  }

  public void setActive(boolean active) {
    this.active = Objects.requireNonNull(active, "active");
  }
}
