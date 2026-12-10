package dev.pallattu.export.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-JDK RFC 8259 JSON parser and serializer with depth protection.
 */
final class SimpleJson {
  private static final int MAX_DEPTH = 64;

  static final class JsonParseException extends RuntimeException {
    JsonParseException(String message) {
      super(message);
    }
  }

  private SimpleJson() {}

  static Object parse(String json) {
    if (json == null || json.isBlank()) {
      throw new JsonParseException("JSON input must not be null or blank.");
    }
    Parser parser = new Parser(json);
    Object root = parser.parseValue(0);
    parser.skipWhitespace();
    if (!parser.isEof()) {
      throw parser.error("Unexpected trailing character '" + parser.peek() + "'");
    }
    return root;
  }

  static String stringify(Object value, boolean pretty) {
    StringBuilder sb = new StringBuilder(256);
    writeValue(sb, value, pretty, 0);
    return sb.toString();
  }

  private static void writeValue(StringBuilder sb, Object value, boolean pretty, int depth) {
    if (depth > MAX_DEPTH) {
      throw new IllegalArgumentException("JSON nesting exceeds maximum depth of " + MAX_DEPTH + ".");
    }
    if (value == null) {
      sb.append("null");
    } else if (value instanceof Boolean b) {
      sb.append(b ? "true" : "false");
    } else if (value instanceof Double d) {
      if (!Double.isFinite(d)) {
        throw new IllegalArgumentException("Non-finite Double cannot be serialized to JSON.");
      }
      if (d == Math.rint(d) && Math.abs(d) < 1e15) {
        sb.append(d.longValue());
      } else {
        sb.append(d);
      }
    } else if (value instanceof Float f) {
      if (!Float.isFinite(f)) {
        throw new IllegalArgumentException("Non-finite Float cannot be serialized to JSON.");
      }
      sb.append(f);
    } else if (value instanceof Number n) {
      sb.append(n);
    } else if (value instanceof CharSequence s) {
      writeString(sb, s.toString());
    } else if (value instanceof List<?> list) {
      writeArray(sb, list, pretty, depth);
    } else if (value instanceof Map<?, ?> map) {
      writeObject(sb, map, pretty, depth);
    } else {
      writeString(sb, String.valueOf(value));
    }
  }

  private static void writeArray(StringBuilder sb, List<?> list, boolean pretty, int depth) {
    if (list.isEmpty()) {
      sb.append("[]");
      return;
    }
    sb.append('[');
    for (int i = 0; i < list.size(); i++) {
      if (i > 0) sb.append(',');
      if (pretty) {
        sb.append('\n');
        indent(sb, depth + 1);
      }
      writeValue(sb, list.get(i), pretty, depth + 1);
    }
    if (pretty) {
      sb.append('\n');
      indent(sb, depth);
    }
    sb.append(']');
  }

  private static void writeObject(StringBuilder sb, Map<?, ?> map, boolean pretty, int depth) {
    if (map.isEmpty()) {
      sb.append("{}");
      return;
    }
    sb.append('{');
    boolean first = true;
    for (Map.Entry<?, ?> entry : map.entrySet()) {
      if (!first) sb.append(',');
      first = false;
      if (pretty) {
        sb.append('\n');
        indent(sb, depth + 1);
      }
      writeString(sb, String.valueOf(entry.getKey()));
      sb.append(pretty ? ": " : ":");
      writeValue(sb, entry.getValue(), pretty, depth + 1);
    }
    if (pretty) {
      sb.append('\n');
      indent(sb, depth);
    }
    sb.append('}');
  }

  private static void writeString(StringBuilder sb, String s) {
    sb.append('"');
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '"' -> sb.append("\\\"");
        case '\\' -> sb.append("\\\\");
        case '\b' -> sb.append("\\b");
        case '\f' -> sb.append("\\f");
        case '\n' -> sb.append("\\n");
        case '\r' -> sb.append("\\r");
        case '\t' -> sb.append("\\t");
        default -> {
          if (c < 0x20) {
            sb.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
          } else {
            sb.append(c);
          }
        }
      }
    }
    sb.append('"');
  }

  private static void indent(StringBuilder sb, int level) {
    for (int i = 0; i < level; i++) {
      sb.append("  ");
    }
  }

  private static final class Parser {
    private final String src;
    private final int len;
    private int pos;

    Parser(String src) {
      this.src = src;
      this.len = src.length();
    }

    boolean isEof() {
      return pos >= len;
    }

    char peek() {
      return src.charAt(pos);
    }

    void skipWhitespace() {
      while (pos < len) {
        char c = src.charAt(pos);
        if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
          pos++;
        } else {
          break;
        }
      }
    }

    Object parseValue(int depth) {
      if (depth > MAX_DEPTH) {
        throw error("JSON nesting exceeds maximum depth of " + MAX_DEPTH);
      }
      skipWhitespace();
      if (isEof()) {
        throw error("Unexpected end of JSON input");
      }
      char c = peek();
      return switch (c) {
        case '{' -> parseObject(depth + 1);
        case '[' -> parseArray(depth + 1);
        case '"' -> parseString();
        case 't', 'f' -> parseBoolean();
        case 'n' -> parseNull();
        default -> {
          if (c == '-' || (c >= '0' && c <= '9')) {
            yield parseNumber();
          }
          throw error("Unexpected character '" + c + "'");
        }
      };
    }

    private Map<String, Object> parseObject(int depth) {
      pos++; // '{'
      Map<String, Object> map = new LinkedHashMap<>();
      skipWhitespace();
      if (!isEof() && peek() == '}') {
        pos++;
        return map;
      }
      while (true) {
        skipWhitespace();
        if (isEof() || peek() != '"') {
          throw error("Expected object property name string");
        }
        String key = parseString();
        skipWhitespace();
        if (isEof() || peek() != ':') {
          throw error("Expected ':' after property name \"" + key + "\"");
        }
        pos++;
        Object val = parseValue(depth);
        map.put(key, val);
        skipWhitespace();
        if (isEof()) {
          throw error("Unterminated JSON object");
        }
        char next = peek();
        if (next == '}') {
          pos++;
          return map;
        }
        if (next != ',') {
          throw error("Expected ',' or '}' in object, got '" + next + "'");
        }
        pos++;
      }
    }

    private List<Object> parseArray(int depth) {
      pos++; // '['
      List<Object> list = new ArrayList<>();
      skipWhitespace();
      if (!isEof() && peek() == ']') {
        pos++;
        return list;
      }
      while (true) {
        list.add(parseValue(depth));
        skipWhitespace();
        if (isEof()) {
          throw error("Unterminated JSON array");
        }
        char next = peek();
        if (next == ']') {
          pos++;
          return list;
        }
        if (next != ',') {
          throw error("Expected ',' or ']' in array, got '" + next + "'");
        }
        pos++;
      }
    }

    private String parseString() {
      pos++; // '"'
      StringBuilder sb = new StringBuilder();
      while (pos < len) {
        char c = src.charAt(pos++);
        if (c == '"') {
          return sb.toString();
        }
        if (c < 0x20) {
          throw error("Unescaped control character in JSON string");
        }
        if (c == '\\') {
          if (pos >= len) {
            throw error("Unterminated escape sequence in JSON string");
          }
          char esc = src.charAt(pos++);
          switch (esc) {
            case '"' -> sb.append('"');
            case '\\' -> sb.append('\\');
            case '/' -> sb.append('/');
            case 'b' -> sb.append('\b');
            case 'f' -> sb.append('\f');
            case 'n' -> sb.append('\n');
            case 'r' -> sb.append('\r');
            case 't' -> sb.append('\t');
            case 'u' -> {
              if (pos + 4 > len) {
                throw error("Incomplete unicode escape sequence");
              }
              String hex = src.substring(pos, pos + 4);
              pos += 4;
              try {
                sb.append((char) Integer.parseInt(hex, 16));
              } catch (NumberFormatException ex) {
                throw error("Invalid unicode escape \\u" + hex);
              }
            }
            default -> throw error("Invalid escape sequence '\\" + esc + "'");
          }
        } else {
          sb.append(c);
        }
      }
      throw error("Unterminated JSON string");
    }

    private Boolean parseBoolean() {
      if (src.startsWith("true", pos)) {
        pos += 4;
        return Boolean.TRUE;
      }
      if (src.startsWith("false", pos)) {
        pos += 5;
        return Boolean.FALSE;
      }
      throw error("Invalid boolean literal");
    }

    private Object parseNull() {
      if (src.startsWith("null", pos)) {
        pos += 4;
        return null;
      }
      throw error("Invalid null literal");
    }

    private Number parseNumber() {
      int start = pos;
      if (peek() == '-') {
        pos++;
      }
      if (pos >= len) {
        throw error("Invalid number after '-'");
      }
      char firstDigit = src.charAt(pos);
      if (firstDigit == '0') {
        pos++;
        if (pos < len && isDigit(src.charAt(pos))) {
          throw error("Leading zeros are not allowed in JSON numbers");
        }
      } else if (firstDigit >= '1' && firstDigit <= '9') {
        while (pos < len && isDigit(src.charAt(pos))) {
          pos++;
        }
      } else {
        throw error("Expected digit in JSON number");
      }

      boolean isFloating = false;
      if (pos < len && src.charAt(pos) == '.') {
        isFloating = true;
        pos++;
        if (pos >= len || !isDigit(src.charAt(pos))) {
          throw error("Expected digit after decimal point in JSON number");
        }
        while (pos < len && isDigit(src.charAt(pos))) {
          pos++;
        }
      }
      if (pos < len && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
        isFloating = true;
        pos++;
        if (pos < len && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) {
          pos++;
        }
        if (pos >= len || !isDigit(src.charAt(pos))) {
          throw error("Expected exponent digit in JSON number");
        }
        while (pos < len && isDigit(src.charAt(pos))) {
          pos++;
        }
      }

      String token = src.substring(start, pos);
      if (!isFloating) {
        try {
          return Long.parseLong(token);
        } catch (NumberFormatException ignored) {
          // Fall through to Double for integers exceeding 64-bit signed range.
        }
      }
      double parsed = Double.parseDouble(token);
      if (!Double.isFinite(parsed)) {
        throw error("Number out of finite double range: " + token);
      }
      return parsed;
    }

    private static boolean isDigit(char c) {
      return c >= '0' && c <= '9';
    }

    private JsonParseException error(String message) {
      return new JsonParseException(message + " at index " + pos + ".");
    }
  }
}
