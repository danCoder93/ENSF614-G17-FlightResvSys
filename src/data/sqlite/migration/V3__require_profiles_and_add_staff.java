package data.sqlite.migration;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.CRC32;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/**
 * Adds shared staff identities and guards the account/profile relationship without table rebuilds.
 */
public class V3__require_profiles_and_add_staff extends BaseJavaMigration {
  private static final String POLICY_REVISION = "package-a-profile-integrity-v1";
  private static final String CONTACT_EMAIL_BACKFILL_SQL =
      "UPDATE customer_profile SET contact_email = "
          + "(SELECT email_normalized FROM user_account WHERE account_id = customer_profile.account_id) "
          + "WHERE contact_email IS NULL OR length(trim(contact_email)) = 0";
  private static final String STAFF_CUSTOMER_PROFILE_BACKFILL_SQL =
      "INSERT INTO customer_profile(account_id, first_name, last_name, contact_email, created_at_utc) "
          + "SELECT account.account_id, ?, ?, account.email_normalized, account.created_at_utc "
          + "FROM user_account account "
          + "WHERE account.email_normalized = ? "
          + "AND account.role IN ('FLIGHT_AGENT', 'SYSTEM_ADMINISTRATOR') "
          + "AND NOT EXISTS (SELECT 1 FROM customer_profile profile "
          + "WHERE profile.account_id = account.account_id)";
  private static final String INSERT_STAFF_IDENTITIES_SQL =
      "INSERT INTO staff_profile(account_id, employee_number) "
          + "SELECT account_id, 'EMP-' || printf('%06d', account_id) "
          + "FROM user_account WHERE role IN ('FLIGHT_AGENT', 'SYSTEM_ADMINISTRATOR') "
          + "ORDER BY account_id";
  private static final String STAFF_TABLE =
      "CREATE TABLE staff_profile ("
          + "account_id INTEGER PRIMARY KEY CHECK(account_id > 0) "
          + "REFERENCES user_account(account_id) ON UPDATE RESTRICT ON DELETE RESTRICT, "
          + "employee_number TEXT NOT NULL UNIQUE "
          + "CHECK(length(employee_number) BETWEEN 1 AND 64))";
  private static final String INSERT_GUARD =
      "CREATE TRIGGER trg_customer_profile_required_insert "
          + "BEFORE INSERT ON customer_profile "
          + "WHEN NEW.account_id IS NULL OR NEW.contact_email IS NULL "
          + "OR length(trim(NEW.contact_email)) = 0 "
          + "BEGIN SELECT RAISE(ABORT, 'customer profile requires account and contact email'); END";
  private static final String UPDATE_GUARD =
      "CREATE TRIGGER trg_customer_profile_required_update "
          + "BEFORE UPDATE OF account_id, contact_email ON customer_profile "
          + "WHEN NEW.account_id IS NULL OR NEW.contact_email IS NULL "
          + "OR length(trim(NEW.contact_email)) = 0 "
          + "BEGIN SELECT RAISE(ABORT, 'customer profile requires account and contact email'); END";

  @Override
  public Integer getChecksum() {
    String payload =
        String.join(
            "\n",
            POLICY_REVISION,
            "email-policy:trim-external;single-at;nonempty-local;dotted-domain;ROOT-lowercase-login;case-preserving-contact;max-254-codepoints;reject-invalid-UTF16-and-NUL",
            "fixture:demo.agent@flight-resv.test|Demo|Agent",
            "fixture:demo.admin@flight-resv.test|Demo|Administrator",
            "employee-format:EMP-+ASCII-zero-padding-to-6",
            CONTACT_EMAIL_BACKFILL_SQL,
            STAFF_CUSTOMER_PROFILE_BACKFILL_SQL,
            STAFF_TABLE,
            INSERT_STAFF_IDENTITIES_SQL,
            INSERT_GUARD,
            UPDATE_GUARD);
    CRC32 crc32 = new CRC32();
    crc32.update(payload.getBytes(StandardCharsets.UTF_8));
    return (int) crc32.getValue();
  }

  @Override
  public void migrate(Context context) throws Exception {
    Connection connection = context.getConnection();
    validateAccountEmails(connection);
    rejectUnlinkedProfiles(connection);
    fillMissingContactEmails(connection);
    addKnownStaffCustomerProfiles(connection);
    rejectAccountsWithoutProfiles(connection);
    validateProfileEmails(connection);

    execute(connection, STAFF_TABLE);
    insertStaffProfiles(connection);
    execute(connection, INSERT_GUARD);
    execute(connection, UPDATE_GUARD);
    validateFinalState(connection);
  }

  private static void validateAccountEmails(Connection connection) throws SQLException {
    List<String> incompatible = new ArrayList<>();
    try (Statement statement = connection.createStatement();
        ResultSet result =
            statement.executeQuery(
                "SELECT account_id, email_normalized FROM user_account ORDER BY account_id")) {
      while (result.next()) {
        String email = result.getString("email_normalized");
        if (!isCanonicalEmail(email)) {
          incompatible.add(Long.toString(result.getLong("account_id")));
        }
      }
    }
    if (!incompatible.isEmpty()) {
      throw migrationFailure(
          "Noncanonical login email for account IDs " + String.join(", ", incompatible));
    }
  }

  private static void rejectUnlinkedProfiles(Connection connection) throws SQLException {
    List<String> profileIds = new ArrayList<>();
    try (Statement statement = connection.createStatement();
        ResultSet result =
            statement.executeQuery(
                "SELECT customer_id FROM customer_profile WHERE account_id IS NULL ORDER BY customer_id")) {
      while (result.next()) {
        profileIds.add(Long.toString(result.getLong(1)));
      }
    }
    if (!profileIds.isEmpty()) {
      throw migrationFailure(
          "Unlinked customer profile IDs require reconciliation: " + String.join(", ", profileIds));
    }
  }

  private static void fillMissingContactEmails(Connection connection) throws SQLException {
    try (PreparedStatement update = connection.prepareStatement(CONTACT_EMAIL_BACKFILL_SQL)) {
      update.executeUpdate();
    }
  }

  private static void addKnownStaffCustomerProfiles(Connection connection) throws SQLException {
    addKnownStaffCustomerProfile(connection, "demo.agent@flight-resv.test", "Demo", "Agent");
    addKnownStaffCustomerProfile(
        connection, "demo.admin@flight-resv.test", "Demo", "Administrator");
  }

  private static void addKnownStaffCustomerProfile(
      Connection connection, String email, String firstName, String lastName) throws SQLException {
    try (PreparedStatement insert =
        connection.prepareStatement(STAFF_CUSTOMER_PROFILE_BACKFILL_SQL)) {
      insert.setString(1, firstName);
      insert.setString(2, lastName);
      insert.setString(3, email);
      insert.executeUpdate();
    }
  }

  private static void rejectAccountsWithoutProfiles(Connection connection) throws SQLException {
    List<String> accountIds = new ArrayList<>();
    String sql =
        "SELECT account.account_id FROM user_account account "
            + "LEFT JOIN customer_profile profile ON profile.account_id = account.account_id "
            + "WHERE profile.customer_id IS NULL ORDER BY account.account_id";
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      while (result.next()) {
        accountIds.add(Long.toString(result.getLong(1)));
      }
    }
    if (!accountIds.isEmpty()) {
      throw migrationFailure(
          "Accounts without customer profiles require reconciliation: "
              + String.join(", ", accountIds));
    }
  }

  private static void validateProfileEmails(Connection connection) throws SQLException {
    List<String> profileIds = new ArrayList<>();
    try (Statement statement = connection.createStatement();
        ResultSet result =
            statement.executeQuery(
                "SELECT customer_id, contact_email FROM customer_profile ORDER BY customer_id")) {
      while (result.next()) {
        if (!isValidEmail(result.getString("contact_email"), false)) {
          profileIds.add(Long.toString(result.getLong("customer_id")));
        }
      }
    }
    if (!profileIds.isEmpty()) {
      throw migrationFailure(
          "Invalid contact email for customer profile IDs " + String.join(", ", profileIds));
    }
  }

  private static void insertStaffProfiles(Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.executeUpdate(INSERT_STAFF_IDENTITIES_SQL);
    }
  }

  private static void validateFinalState(Connection connection) throws SQLException {
    if (scalar(
            connection,
            "SELECT count(*) FROM customer_profile WHERE account_id IS NULL OR contact_email IS NULL OR length(trim(contact_email)) = 0")
        != 0) {
      throw migrationFailure("Customer profile integrity check failed");
    }
    if (scalar(
            connection,
            "SELECT count(*) FROM user_account account LEFT JOIN customer_profile profile ON profile.account_id=account.account_id WHERE profile.customer_id IS NULL")
        != 0) {
      throw migrationFailure("Account/profile count check failed");
    }
    if (scalar(
            connection,
            "SELECT count(*) FROM user_account account LEFT JOIN staff_profile staff ON staff.account_id=account.account_id WHERE account.role IN ('FLIGHT_AGENT','SYSTEM_ADMINISTRATOR') AND staff.account_id IS NULL")
        != 0) {
      throw migrationFailure("Staff account/profile count check failed");
    }
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery("PRAGMA foreign_key_check")) {
      if (result.next()) {
        throw migrationFailure("Foreign-key integrity check failed");
      }
    }
  }

  private static boolean isCanonicalEmail(String email) {
    return isValidEmail(email, true);
  }

  private static boolean isValidEmail(String email, boolean requireCanonicalLowercase) {
    if (email == null || email.isEmpty() || email.codePointCount(0, email.length()) > 254) {
      return false;
    }
    for (int i = 0; i < email.length(); i++) {
      char character = email.charAt(i);
      if (character == '\u0000'
          || Character.isHighSurrogate(character)
              && (i + 1 >= email.length() || !Character.isLowSurrogate(email.charAt(++i)))
          || Character.isLowSurrogate(character)) {
        return false;
      }
    }
    if (!email.equals(email.strip())
        || (requireCanonicalLowercase && !email.equals(email.toLowerCase(Locale.ROOT)))) {
      return false;
    }
    int at = email.indexOf('@');
    if (at <= 0 || at != email.lastIndexOf('@') || at == email.length() - 1) {
      return false;
    }
    String local = email.substring(0, at);
    String domain = email.substring(at + 1);
    if (containsWhitespaceOrControl(local) || containsWhitespaceOrControl(domain)) {
      return false;
    }
    String[] labels = domain.split("\\.", -1);
    if (labels.length < 2) {
      return false;
    }
    for (String label : labels) {
      if (label.isEmpty() || label.startsWith("-") || label.endsWith("-")) {
        return false;
      }
      for (int i = 0; i < label.length(); ) {
        int codePoint = label.codePointAt(i);
        if (!(Character.isLetterOrDigit(codePoint) || codePoint == '-')) {
          return false;
        }
        i += Character.charCount(codePoint);
      }
    }
    return true;
  }

  private static boolean containsWhitespaceOrControl(String value) {
    for (int i = 0; i < value.length(); ) {
      int codePoint = value.codePointAt(i);
      if (Character.isWhitespace(codePoint) || Character.isISOControl(codePoint)) {
        return true;
      }
      i += Character.charCount(codePoint);
    }
    return false;
  }

  private static int scalar(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement();
        ResultSet result = statement.executeQuery(sql)) {
      if (!result.next()) {
        throw migrationFailure("Migration integrity query returned no result");
      }
      return result.getInt(1);
    }
  }

  private static void execute(Connection connection, String sql) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private static IllegalStateException migrationFailure(String message) {
    return new IllegalStateException(message);
  }
}
