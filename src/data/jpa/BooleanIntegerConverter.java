package data.jpa;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** Maps boolean flags to SQLite INTEGER values constrained to zero or one. */
@Converter(autoApply = true)
public final class BooleanIntegerConverter implements AttributeConverter<Boolean, Integer> {
  @Override
  public Integer convertToDatabaseColumn(Boolean value) {
    return value == null ? null : (value ? 1 : 0);
  }

  @Override
  public Boolean convertToEntityAttribute(Integer value) {
    if (value == null) {
      return null;
    }
    if (value != 0 && value != 1) {
      throw new IllegalArgumentException("Stored boolean flag must be zero or one");
    }
    return value == 1;
  }
}
