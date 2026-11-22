package business.domain.validation;

/** Shared checks for well-formed Unicode text received from users or persisted data. */
public final class TextPolicy {
  private TextPolicy() {}

  public static boolean isWellFormed(String value) {
    if (value == null) {
      return false;
    }
    for (int i = 0; i < value.length(); i++) {
      char current = value.charAt(i);
      if (current == '\u0000') {
        return false;
      }
      if (Character.isHighSurrogate(current)) {
        if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(++i))) {
          return false;
        }
      } else if (Character.isLowSurrogate(current)) {
        return false;
      }
    }
    return true;
  }
}
