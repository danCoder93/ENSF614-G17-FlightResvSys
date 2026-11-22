package data.jpa.entity;

import business.domain.account.AccountStatus;
import business.domain.account.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.Objects;

/** Authentication identity; customer profile details are stored separately. */
@Entity
@Table(
    name = "user_account",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_user_account_email_normalized",
            columnNames = "email_normalized"))
public class UserAccountEntity extends VersionedEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  @Column(name = "account_id", nullable = false, columnDefinition = "INTEGER")
  private Long accountId;

  @Column(name = "email_normalized", nullable = false, length = 254, columnDefinition = "TEXT")
  private String emailNormalized;

  @Column(name = "password_verifier", nullable = false, length = 1024, columnDefinition = "TEXT")
  private String passwordVerifier;

  @Enumerated(EnumType.STRING)
  @Column(name = "role", nullable = false, length = 32, columnDefinition = "TEXT")
  private UserRole role;

  @Enumerated(EnumType.STRING)
  @Column(name = "account_status", nullable = false, length = 16, columnDefinition = "TEXT")
  private AccountStatus accountStatus = AccountStatus.ACTIVE;

  @Column(name = "created_at_utc", nullable = false, length = 24, columnDefinition = "TEXT")
  private Instant createdAtUtc;

  protected UserAccountEntity() {}

  public UserAccountEntity(
      String emailNormalized, String passwordVerifier, UserRole role, Instant createdAtUtc) {
    this.emailNormalized = Objects.requireNonNull(emailNormalized, "emailNormalized");
    this.passwordVerifier = Objects.requireNonNull(passwordVerifier, "passwordVerifier");
    this.role = Objects.requireNonNull(role, "role");
    this.createdAtUtc = Objects.requireNonNull(createdAtUtc, "createdAtUtc");
  }

  public Long getAccountId() {
    return accountId;
  }

  public String getEmailNormalized() {
    return emailNormalized;
  }

  public void setEmailNormalized(String emailNormalized) {
    this.emailNormalized = Objects.requireNonNull(emailNormalized, "emailNormalized");
  }

  public String getPasswordVerifier() {
    return passwordVerifier;
  }

  public void setPasswordVerifier(String passwordVerifier) {
    this.passwordVerifier = Objects.requireNonNull(passwordVerifier, "passwordVerifier");
  }

  public UserRole getRole() {
    return role;
  }

  public void setRole(UserRole role) {
    this.role = Objects.requireNonNull(role, "role");
  }

  public AccountStatus getAccountStatus() {
    return accountStatus;
  }

  public void setAccountStatus(AccountStatus accountStatus) {
    this.accountStatus = Objects.requireNonNull(accountStatus, "accountStatus");
  }

  public Instant getCreatedAtUtc() {
    return createdAtUtc;
  }
}
