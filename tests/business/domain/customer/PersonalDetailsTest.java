package business.domain.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import business.domain.access.AccessFailure;
import org.junit.jupiter.api.Test;

class PersonalDetailsTest {
  @Test
  void trimsAndRetainsUnicodeNamesAndContactEmailCase() {
    var details =
        new PersonalDetails("  Élodie  ", " 李 ", "  Elodie@Example.Test ", " +1 (403) 555-0100 ");

    assertEquals("Élodie", details.firstName());
    assertEquals("李", details.lastName());
    assertEquals("Elodie@Example.Test", details.contactEmail());
    assertEquals("+1 (403) 555-0100", details.phone());
  }

  @Test
  void rejectsBlankOrOverlongNamesAndBlankContactEmail() {
    assertThrows(AccessFailure.class, () -> new PersonalDetails(" ", "Shah", "a@b.test", null));
    assertThrows(
        AccessFailure.class, () -> new PersonalDetails("a".repeat(101), "Shah", "a@b.test", null));
    assertThrows(AccessFailure.class, () -> new PersonalDetails("Sam", "Shah", " ", null));
  }

  @Test
  void acceptsAbsentPhoneAndConvertsBlankPhoneToNull() {
    assertNull(new PersonalDetails("Sam", "Shah", "sam@example.test", null).phone());
    assertNull(new PersonalDetails("Sam", "Shah", "sam@example.test", "  ").phone());
  }

  @Test
  void rejectsMalformedUnicodeAndInvalidPhoneCharacters() {
    assertThrows(
        AccessFailure.class,
        () -> new PersonalDetails("Sam\uD800", "Shah", "sam@example.test", null));
    assertThrows(
        AccessFailure.class,
        () -> new PersonalDetails("Sam", "Shah", "sam@example.test", "+1; DROP TABLE"));
  }
}
