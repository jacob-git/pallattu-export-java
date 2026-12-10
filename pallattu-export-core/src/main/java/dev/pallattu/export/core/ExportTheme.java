package dev.pallattu.export.core;

public record ExportTheme(
    String mode,
    String fontFamily,
    String accentColor,
    String backgroundColor,
    String textColor,
    String mutedTextColor,
    String borderColor
) {
  public static ExportTheme light() {
    return new ExportTheme("light", null, null, null, null, null, null);
  }

  public static ExportTheme dark() {
    return new ExportTheme("dark", null, null, null, null, null, null);
  }
}
