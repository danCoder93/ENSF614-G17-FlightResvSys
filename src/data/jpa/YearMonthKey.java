package data.jpa;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Objects;

/** Formats month primary keys without relying on JPA conversion of identifier attributes. */
public final class YearMonthKey {
  private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;

  private YearMonthKey() {}

  public static String format(YearMonth value) {
    Objects.requireNonNull(value, "value");
    if (value.getYear() < 1 || value.getYear() > 9999) {
      throw new IllegalArgumentException("Month year must be between 0001 and 9999");
    }
    return FORMATTER.format(value.atDay(1));
  }

  public static YearMonth parse(String value) {
    Objects.requireNonNull(value, "value");
    try {
      var date = java.time.LocalDate.parse(value, FORMATTER);
      if (date.getDayOfMonth() != 1 || !Objects.equals(value, FORMATTER.format(date))) {
        throw new IllegalArgumentException("Month key must be the canonical first day YYYY-MM-01");
      }
      return YearMonth.from(date);
    } catch (DateTimeParseException exception) {
      throw new IllegalArgumentException(
          "Month key must use canonical YYYY-MM-01 format", exception);
    }
  }
}
