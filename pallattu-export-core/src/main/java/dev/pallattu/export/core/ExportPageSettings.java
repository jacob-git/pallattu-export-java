package dev.pallattu.export.core;

public record ExportPageSettings(
    String pdfSize,
    String orientation,
    String slideAspect,
    ExportMargins marginsPt,
    Boolean repeatTableHeaders,
    Boolean showPageNumbers,
    String headerText,
    String footerText
) {
  public static ExportPageSettings defaults() {
    return new ExportPageSettings("letter", "portrait", "16:9", null, true, false, null, null);
  }
}
