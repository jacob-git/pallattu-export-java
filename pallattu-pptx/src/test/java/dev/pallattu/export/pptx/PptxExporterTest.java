package dev.pallattu.export.pptx;

import static org.junit.jupiter.api.Assertions.*;

import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.core.ExportValidationException;
import java.util.List;
import org.junit.jupiter.api.Test;

class PptxExporterTest {
  @Test
  void validatesDocumentBeforeMilestoneJ2WriterExecution() {
    assertEquals("ECMA-376", PptxExporter.STANDARD);
    ExportDocument invalid = new ExportDocument(1, null, "", null, null, null, null, null, null, List.of(), null);
    assertThrows(ExportValidationException.class, () -> PptxExporter.export(invalid, PptxExportOptions.defaults()));

    ExportDocument valid = ExportDocument.builder("Sample Deck")
        .addSection(ExportSection.of("Intro", List.of(ExportBlock.TextBlock.paragraph("Hello"))))
        .build();
    assertThrows(UnsupportedOperationException.class, () -> PptxExporter.export(valid, PptxExportOptions.defaults()));
  }
}
