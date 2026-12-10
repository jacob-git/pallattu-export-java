package dev.pallattu.export.core;

import java.text.NumberFormat;
import java.util.Currency;
import java.util.Locale;

public final class ExportValueFormatter {
  private ExportValueFormatter() {}

  public static String formatTableCellValue(Object value, String format, String localeTag) {
    if (value == null) return "";
    if (value instanceof Boolean b) return b ? "Yes" : "No";
    if (value instanceof Number n) {
      double d = n.doubleValue();
      if (!Double.isFinite(d)) return "";
      Locale locale = localeTag == null || localeTag.isBlank()
          ? Locale.US
          : Locale.forLanguageTag(localeTag);
      if (locale.getCountry().isEmpty()) {
        locale = Locale.US;
      }

      if ("currency".equals(format)) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(locale);
        nf.setCurrency(Currency.getInstance("USD"));
        nf.setMaximumFractionDigits(Math.abs(d) >= 100.0 ? 0 : 2);
        return nf.format(d);
      }
      if ("percent".equals(format)) {
        double pct = Math.abs(d) <= 1.0 ? d : d / 100.0;
        NumberFormat nf = NumberFormat.getPercentInstance(locale);
        nf.setMaximumFractionDigits(1);
        return nf.format(pct);
      }
      if ("number".equals(format)) {
        NumberFormat nf = NumberFormat.getNumberInstance(locale);
        nf.setMaximumFractionDigits(2);
        return nf.format(d);
      }
      return n instanceof Double || n instanceof Float
          ? (d == Math.rint(d) ? Long.toString((long) d) : Double.toString(d))
          : n.toString();
    }
    return value.toString();
  }

  public static String defaultFileName(String title, String ext, String explicit) {
    String cleanExt = ext.startsWith(".") ? ext.substring(1) : ext;
    if (explicit != null && !explicit.isBlank()) {
      String trimmed = explicit.trim();
      String suffix = "." + cleanExt;
      return trimmed.toLowerCase(Locale.ROOT).endsWith(suffix) ? trimmed : trimmed + suffix;
    }
    String raw = title == null ? "" : title.toLowerCase(Locale.ROOT);
    String slug = raw.replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
    return (slug.isEmpty() ? "export" : slug) + "." + cleanExt;
  }
}
