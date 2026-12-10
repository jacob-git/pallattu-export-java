package dev.pallattu.export.core;

import java.util.Locale;
import java.util.regex.Pattern;

public record ExportResolvedTheme(
    boolean dark,
    String fontFamily,
    String accent,
    String background,
    String surface,
    String surfaceAlt,
    String text,
    String mutedText,
    String border,
    String tableHeaderBg,
    String tableHeaderText,
    String positive,
    String negative,
    String warning,
    String info
) {
  private static final Pattern HEX6 = Pattern.compile("^#?([0-9a-fA-F]{6})$");
  private static final Pattern HEX3 = Pattern.compile("^#?([0-9a-fA-F]{3})$");
  private static final Pattern GENERIC_FONT =
      Pattern.compile("^(system-ui|sans-serif|serif|monospace|-apple-system)$", Pattern.CASE_INSENSITIVE);

  public static String normalizeHexColor(String raw, String fallback) {
    if (raw == null) return fallback;
    String trimmed = raw.trim();
    var m6 = HEX6.matcher(trimmed);
    if (m6.matches()) {
      return m6.group(1).toUpperCase(Locale.ROOT);
    }
    var m3 = HEX3.matcher(trimmed);
    if (m3.matches()) {
      String h = m3.group(1).toUpperCase(Locale.ROOT);
      return "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
    }
    return fallback;
  }

  private static String resolveFontFamily(String fontFamily) {
    if (fontFamily == null || fontFamily.isBlank()) return "Arial";
    String first = fontFamily.split(",")[0].replace("'", "").replace("\"", "").trim();
    if (first.isEmpty() || GENERIC_FONT.matcher(first).matches()) {
      return "Arial";
    }
    return first;
  }

  public static ExportResolvedTheme resolve(ExportTheme theme) {
    boolean isDark = theme != null && "dark".equalsIgnoreCase(theme.mode());
    String accent = normalizeHexColor(theme != null ? theme.accentColor() : null, isDark ? "3B82F6" : "2563EB");
    String background = normalizeHexColor(theme != null ? theme.backgroundColor() : null, isDark ? "0F172A" : "FFFFFF");
    String text = normalizeHexColor(theme != null ? theme.textColor() : null, isDark ? "F8FAFC" : "0F172A");
    String mutedText = normalizeHexColor(theme != null ? theme.mutedTextColor() : null, isDark ? "94A3B8" : "475569");
    String border = normalizeHexColor(theme != null ? theme.borderColor() : null, isDark ? "334155" : "CBD5E1");

    return new ExportResolvedTheme(
        isDark,
        resolveFontFamily(theme != null ? theme.fontFamily() : null),
        accent,
        background,
        isDark ? "1E293B" : "F8FAFC",
        isDark ? "172033" : "F1F5F9",
        text,
        mutedText,
        border,
        isDark ? "1E293B" : "0F172A",
        "FFFFFF",
        isDark ? "34D399" : "059669",
        isDark ? "F87171" : "DC2626",
        isDark ? "FBBF24" : "D97706",
        accent
    );
  }
}
