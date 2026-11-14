package data.jpa.entity;

import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Composite identity of one immutable reservation snapshot. */
@Embeddable
@Access(AccessType.FIELD)
public class ReservationRevisionId implements Serializable {
  @Column(name = "reservation_id", nullable = false, columnDefinition = "INTEGER")
  private Long reservationId;

  @Column(name = "revision_no", nullable = false, columnDefinition = "INTEGER")
  private Integer revisionNo;

  protected ReservationRevisionId() {}

  public ReservationRevisionId(Long reservationId, Integer revisionNo) {
    this.reservationId = Objects.requireNonNull(reservationId, "reservationId");
    this.revisionNo = Objects.requireNonNull(revisionNo, "revisionNo");
  }

  public Long getReservationId() {
    return reservationId;
  }

  public Integer getRevisionNo() {
    return revisionNo;
  }

  @Override
  public boolean equals(Object other) {
    if (this == other) {
      return true;
    }
    if (!(other instanceof ReservationRevisionId that)) {
      return false;
    }
    return Objects.equals(reservationId, that.reservationId)
        && Objects.equals(revisionNo, that.revisionNo);
  }

  @Override
  public int hashCode() {
    return Objects.hash(reservationId, revisionNo);
  }
}
