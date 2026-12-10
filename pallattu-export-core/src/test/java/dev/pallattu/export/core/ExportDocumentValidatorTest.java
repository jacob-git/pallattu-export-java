package dev.pallattu.export.core;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExportDocumentValidatorTest {

  @Test
  void acceptsValidMultiSectionDocumentAndBundledSchema() throws IOException {
    ExportDocument doc = ExportDocument.builder("Quarterly Operating Review")
        .subtitle("Q4 Summary")
        .page(ExportPageSettings.defaults())
        .theme(ExportTheme.light())
        .addSection(ExportSection.of("Highlights", List.of(
            new ExportBlock.HeadingBlock(1, "Key Metrics"),
            ExportBlock.TextBlock.paragraph("Net revenue rose 14% year over year."),
            new ExportBlock.KpiRowBlock(List.of(
                new ExportBlock.KpiItem("Revenue", "$4.2M", "+14%", "positive"))),
            new ExportBlock.TableBlock(
                "Regional Split",
                List.of(
                    ExportBlock.TableColumn.of("region", "Region", "left", "text"),
                    ExportBlock.TableColumn.of("revenue", "Revenue", "right", "currency")),
                List.of(Map.of("region", "North America", "revenue", 2400000)),
                Map.of("region", "Total", "revenue", 2400000)))))
        .build();

    ExportValidationResult result = ExportDocumentValidator.validate(doc);
    assertTrue(result.valid());
    assertTrue(result.issues().isEmpty());
    assertSame(doc, ExportDocumentValidator.assertValid(doc));

    try (InputStream schemaStream = getClass().getClassLoader().getResourceAsStream("schemas/export-document.v1.schema.json")) {
      assertNotNull(schemaStream, "Bundled export-document.v1.schema.json should exist on classpath");
      String schemaJson = new String(schemaStream.readAllBytes(), StandardCharsets.UTF_8);
      assertTrue(schemaJson.contains("\"const\": 1"));
      assertTrue(schemaJson.contains("ExportTableBlock"));
    }
  }

  @Test
  void rejectsInvalidVersionEmptySectionsDuplicateColumnsAndCredentials() {
    ExportDocument invalid = new ExportDocument(
        99,
        null,
        "   ",
        null,
        null,
        null,
        null,
        null,
        null,
        List.of(ExportSection.of("Bad Section", List.of(
            ExportBlock.TextBlock.paragraph("Authorization Bearer secret_token_123456"),
            new ExportBlock.TableBlock(
                null,
                List.of(
                    ExportBlock.TableColumn.of("dup", "A", "left", "text"),
                    ExportBlock.TableColumn.of("dup", "B", "left", "text")),
                List.of(),
                null)))),
        null
    );

    ExportValidationResult res = ExportDocumentValidator.validate(invalid);
    assertFalse(res.valid());
    List<String> codes = res.issues().stream().map(ExportValidationIssue::code).toList();
    assertTrue(codes.contains("UNSUPPORTED_VERSION"));
    assertTrue(codes.contains("MISSING_FIELD"));
    assertTrue(codes.contains("CREDENTIALS_FORBIDDEN"));
    assertTrue(codes.contains("DUPLICATE_COLUMN_KEY"));
    assertThrows(ExportValidationException.class, () -> ExportDocumentValidator.assertValid(invalid));
  }
}
