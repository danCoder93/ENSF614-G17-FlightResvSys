package data.jpa;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

/** Maps local dates to canonical YYYY-MM-DD text for SQLite. */
@Converter(autoApply = true)
public final class LocalDateIsoConverter implements AttributeConverter<LocalDate, String> {
  private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;

  @Override
  public String convertToDatabaseColumn(LocalDate value) {
    if (value == null) {
      return null;
    }
    if (value.getYear() < 1 || value.getYear() > 9999) {
      throw new IllegalArgumentException("Date year must be between 0001 and 9999");
    }
    return FORMATTER.format(value);
  }

  @Override
  public LocalDate convertToEntityAttribute(String value) {
    if (value == null) {
      return null;
    }
    LocalDate parsed = LocalDate.parse(value, FORMATTER);
    if (!Objects.equals(value, FORMATTER.format(parsed))) {
      throw new IllegalArgumentException("Stored date is not in canonical YYYY-MM-DD format");
    }
    return parsed;
  }
}
