package dev.pallattu.export.pptx;

import dev.pallattu.export.core.ExportArtifact;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportDocumentValidator;

public final class PptxExporter {
  public static final String STANDARD = "ECMA-376";

  private PptxExporter() {}

  public static ExportArtifact export(ExportDocument document, PptxExportOptions options) {
    ExportDocumentValidator.assertValid(document);
    throw new UnsupportedOperationException(
        "PPTX byte serialization is scheduled for Milestone J2 in BACKLOG.md."
    );
  }
}
