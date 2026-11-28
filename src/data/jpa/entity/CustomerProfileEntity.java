package data.jpa.entity;

import business.domain.customer.ProfileStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;

/** Customer contact profile that must be linked to a login account. */
@Entity
@Table(
    name = "customer_profile",
    uniqueConstraints =
        @UniqueConstraint(name = "uq_customer_profile_account", columnNames = "account_id"))
public class CustomerProfileEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "customer_id", nullable = false, columnDefinition = "INTEGER")
  private Long customerId;

  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "account_id",
      unique = true,
      nullable = true,
      foreignKey = @ForeignKey(name = "fk_customer_profile_account"))
  private UserAccountEntity account;

  @Column(name = "first_name", nullable = false, length = 100, columnDefinition = "TEXT")
  private String firstName;

  @Column(name = "last_name", nullable = false, length = 100, columnDefinition = "TEXT")
  private String lastName;

  @Column(name = "contact_email", nullable = true, length = 254, columnDefinition = "TEXT")
  private String contactEmail;

  @Column(name = "phone", length = 40, columnDefinition = "TEXT")
  private String phone;

  @Enumerated(EnumType.STRING)
  @Column(name = "profile_status", nullable = false, length = 16, columnDefinition = "TEXT")
  private ProfileStatus profileStatus = ProfileStatus.ACTIVE;

  @Column(name = "created_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant createdAtUtc;

  protected CustomerProfileEntity() {}

  public CustomerProfileEntity(String firstName, String lastName, Instant createdAtUtc) {
    this.firstName = Objects.requireNonNull(firstName, "firstName");
    this.lastName = Objects.requireNonNull(lastName, "lastName");
    this.createdAtUtc = Objects.requireNonNull(createdAtUtc, "createdAtUtc");
  }

  public Long getCustomerId() {
    return customerId;
  }

  public UserAccountEntity getAccount() {
    return account;
  }

  public void linkAccount(UserAccountEntity account) {
    this.account = Objects.requireNonNull(account, "account");
  }

  public String getFirstName() {
    return firstName;
  }

  public void setFirstName(String firstName) {
    this.firstName = Objects.requireNonNull(firstName, "firstName");
  }

  public String getLastName() {
    return lastName;
  }

  public void setLastName(String lastName) {
    this.lastName = Objects.requireNonNull(lastName, "lastName");
  }

  public String getContactEmail() {
    return contactEmail;
  }

  public void setContactEmail(String contactEmail) {
    this.contactEmail = contactEmail;
  }

  public String getPhone() {
    return phone;
  }

  public void setPhone(String phone) {
    this.phone = phone;
  }

  public ProfileStatus getProfileStatus() {
    return profileStatus;
  }

  public void setProfileStatus(ProfileStatus profileStatus) {
    this.profileStatus = Objects.requireNonNull(profileStatus, "profileStatus");
  }

  public Instant getCreatedAtUtc() {
    return createdAtUtc;
  }
}
