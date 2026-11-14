package data.jpa.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

/** Shared optimistic concurrency token for mutable persistence records. */
@MappedSuperclass
public abstract class VersionedEntity {
  @Version
  @Column(name = "version", nullable = false, columnDefinition = "INTEGER DEFAULT 0")
  private Long version;

  protected VersionedEntity() {}

  public Long getVersion() {
    return version;
  }
}
