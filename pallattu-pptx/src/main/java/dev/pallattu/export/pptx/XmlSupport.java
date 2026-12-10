package dev.pallattu.export.pptx;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class XmlSupport {
  private static final Pattern NUM_ENTITY_RE = Pattern.compile("&#(x?[0-9a-fA-F]+);");

  private XmlSupport() {}

  public static String escapeXml(String text) {
    if (text == null || text.isEmpty()) return "";
    StringBuilder sb = new StringBuilder(text.length() + 16);
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      // Strip XML 1.0 forbidden control characters (preserve HT, LF, CR)
      if ((c < 0x20 && c != '\t' && c != '\n' && c != '\r') || c == 0xFFFE || c == 0xFFFF) {
        continue;
      }
      switch (c) {
        case '&' -> sb.append("&amp;");
        case '<' -> sb.append("&lt;");
        case '>' -> sb.append("&gt;");
        case '"' -> sb.append("&quot;");
        case '\'' -> sb.append("&apos;");
        default -> sb.append(c);
      }
    }
    return sb.toString();
  }

  public static String decodeXmlEntities(String text) {
    if (text == null || text.isEmpty() || !text.contains("&")) return text == null ? "" : text;
    Matcher m = NUM_ENTITY_RE.matcher(text);
    StringBuilder sb = new StringBuilder(text.length());
    while (m.find()) {
      String token = m.group(1);
      int codePoint = token.startsWith("x") || token.startsWith("X")
          ? Integer.parseInt(token.substring(1), 16)
          : Integer.parseInt(token, 10);
      String replacement = Character.isValidCodePoint(codePoint) ? new String(Character.toChars(codePoint)) : "";
      m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
    }
    m.appendTail(sb);

    return sb.toString()
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'");
  }
}
