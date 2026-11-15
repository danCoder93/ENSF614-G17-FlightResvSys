package data.jpa;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** Maps instants to canonical UTC text with fixed millisecond precision for SQLite. */
@Converter(autoApply = true)
public final class InstantUtcMillisConverter implements AttributeConverter<Instant, String> {
  private static final DateTimeFormatter FORMATTER =
      new DateTimeFormatterBuilder().appendInstant(3).toFormatter();

  @Override
  public String convertToDatabaseColumn(Instant value) {
    if (value == null) {
      return null;
    }

    Instant normalized = value.truncatedTo(ChronoUnit.MILLIS);
    int year = LocalDateTime.ofInstant(normalized, ZoneOffset.UTC).getYear();
    if (year < 1 || year > 9999) {
      throw new IllegalArgumentException("UTC timestamp year must be between 0001 and 9999");
    }
    return FORMATTER.format(normalized);
  }

  @Override
  public Instant convertToEntityAttribute(String value) {
    if (value == null) {
      return null;
    }

    Instant parsed = Instant.parse(value);
    String canonical = convertToDatabaseColumn(parsed);
    if (!Objects.equals(value, canonical)) {
      throw new IllegalArgumentException(
          "Stored UTC timestamp is not in canonical millisecond format");
    }
    return parsed;
  }
}
