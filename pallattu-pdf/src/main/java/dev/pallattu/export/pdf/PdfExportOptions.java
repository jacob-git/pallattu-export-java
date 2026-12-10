package dev.pallattu.export.pdf;

public record PdfExportOptions(
    String pdfSize,
    String orientation,
    boolean repeatTableHeaders,
    boolean showPageNumbers,
    String fileName
) {
  public static PdfExportOptions defaults() {
    return new PdfExportOptions("letter", "portrait", true, false, null);
  }
}
