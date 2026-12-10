package dev.pallattu.export.pdf2pptx;

public record PdfToPptxOptions(
    PdfToPptxMode mode,
    int dpi,
    int maxPdfBytes,
    int maxPages,
    boolean includeSpeakerNotes,
    String fileName
) {
  public static final int DEFAULT_MAX_PDF_BYTES = 25 * 1024 * 1024;
  public static final int DEFAULT_MAX_PAGES = 100;

  public static PdfToPptxOptions defaults() {
    return new PdfToPptxOptions(
        PdfToPptxMode.VISUAL,
        150,
        DEFAULT_MAX_PDF_BYTES,
        DEFAULT_MAX_PAGES,
        true,
        null
    );
  }
}
