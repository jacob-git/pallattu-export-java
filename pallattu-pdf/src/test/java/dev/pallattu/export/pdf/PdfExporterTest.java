package dev.pallattu.export.pdf;

import static org.junit.jupiter.api.Assertions.*;

import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.core.ExportValidationException;
import java.util.List;
import org.junit.jupiter.api.Test;

class PdfExporterTest {
  @Test
  void validatesDocumentBeforeMilestoneJ3WriterExecution() {
    assertEquals("ISO-32000", PdfExporter.STANDARD);
    ExportDocument invalid = new ExportDocument(1, null, "", null, null, null, null, null, null, List.of(), null);
    assertThrows(ExportValidationException.class, () -> PdfExporter.export(invalid, PdfExportOptions.defaults()));

    ExportDocument valid = ExportDocument.builder("Sample PDF")
        .addSection(ExportSection.of("Overview", List.of(ExportBlock.TextBlock.paragraph("Hello"))))
        .build();
    assertThrows(UnsupportedOperationException.class, () -> PdfExporter.export(valid, PdfExportOptions.defaults()));
  }
}
