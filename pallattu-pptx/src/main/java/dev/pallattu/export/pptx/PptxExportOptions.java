package dev.pallattu.export.pptx;

public record PptxExportOptions(
    String slideAspect,
    boolean includeCoverSlide,
    boolean includeSpeakerNotes,
    String author,
    String fileName
) {
  public static PptxExportOptions defaults() {
    return new PptxExportOptions("16:9", true, true, null, null);
  }
}
