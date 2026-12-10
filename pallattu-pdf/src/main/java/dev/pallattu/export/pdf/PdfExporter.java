package dev.pallattu.export.pdf;

import dev.pallattu.export.core.ExportArtifact;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportDocumentValidator;

public final class PdfExporter {
  public static final String STANDARD = "ISO-32000";

  private PdfExporter() {}

  public static ExportArtifact export(ExportDocument document, PdfExportOptions options) {
    ExportDocumentValidator.assertValid(document);
    throw new UnsupportedOperationException(
        "PDF byte serialization is scheduled for Milestone J3 in BACKLOG.md."
    );
  }
}
