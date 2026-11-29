package presentation.access;

/** Escapes user-controlled text before it is assigned to Swing components that parse HTML. */
final class LiteralText {
  private LiteralText() {}

  static String escapeForSwingHtml(String text) {
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
  }
}
