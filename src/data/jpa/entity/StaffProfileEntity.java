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
import java.util.Objects;

/** Common immutable staff identity using the account ID as its shared primary key. */
@Entity
@Table(name = "staff_profile")
public class StaffProfileEntity {
  @Id
  @Column(name = "account_id", nullable = false, columnDefinition = "INTEGER")
  private Long accountId;

  @MapsId
  @OneToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(
      name = "account_id",
      nullable = false,
      foreignKey = @ForeignKey(name = "fk_staff_profile_account"))
  private UserAccountEntity account;

  @Column(name = "employee_number", nullable = false, length = 64, columnDefinition = "TEXT")
  private String employeeNumber;

  protected StaffProfileEntity() {}

  public StaffProfileEntity(UserAccountEntity account, String employeeNumber) {
    this.account = Objects.requireNonNull(account, "account");
    this.employeeNumber = Objects.requireNonNull(employeeNumber, "employeeNumber");
  }

  public Long getAccountId() {
    return accountId;
  }

  public UserAccountEntity getAccount() {
    return account;
  }

  public String getEmployeeNumber() {
    return employeeNumber;
  }
}
