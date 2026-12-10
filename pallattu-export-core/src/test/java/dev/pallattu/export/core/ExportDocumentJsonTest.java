package dev.pallattu.export.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExportDocumentJsonTest {
  @Test
  void roundTripsFullExportDocumentWithAllBlockTypesAndEscapes() {
    Map<String, Object> nullCellRow = new LinkedHashMap<>();
    nullCellRow.put("region", "EMEA \"North\"\nLine2");
    nullCellRow.put("revenue", 1250000L);
    nullCellRow.put("active", true);
    nullCellRow.put("notes", null);

    ExportDocument original = ExportDocument.builder("Annual Review \u20AC & \"Quotes\"")
        .id("doc-01")
        .subtitle("Consolidated\tSummary")
        .author("Finance Team")
        .createdAt("2026-12-10T06:30:00Z")
        .locale("en-US")
        .theme(new ExportTheme("dark", "Inter", "#2563eb", "#0f172a", "#f8fafc", "#94a3b8", "#334155"))
        .page(new ExportPageSettings(
            "a4", "landscape", "16:9", new ExportMargins(36, 40, 36, 40), true, true, "Top", "Bottom"))
        .speakerNotes("Executive deck speaker notes")
        .addSection(new ExportSection(
            "sec-1",
            "Overview",
            "Quarter over quarter",
            false,
            "Section notes",
            List.of(
                new ExportBlock.HeadingBlock(2, "Key Metrics"),
                ExportBlock.TextBlock.paragraph("Net margin expanded cleanly."),
                ExportBlock.TextBlock.bullets(List.of("Point A", "Point B")),
                ExportBlock.TextBlock.callout("All SLAs passed.", "positive"),
                new ExportBlock.KpiRowBlock(List.of(
                    new ExportBlock.KpiItem("Revenue", "$4.2M", "+14%", "positive"),
                    new ExportBlock.KpiItem("Churn", "1.2%", "-0.3%", "neutral")
                )),
                new ExportBlock.TableBlock(
                    "Regional Table",
                    List.of(
                        new ExportBlock.TableColumn("region", "Region", "left", 0.4, "text"),
                        new ExportBlock.TableColumn("revenue", "Revenue", "right", 0.3, "currency"),
                        new ExportBlock.TableColumn("active", "Active", "center", 0.15, "text"),
                        new ExportBlock.TableColumn("notes", "Notes", "left", 0.15, "text")
                    ),
                    List.of(nullCellRow),
                    Map.of("region", "Total", "revenue", 1250000L)
                ),
                new ExportBlock.ImageBlock(
                    "data:image/png;base64,AAAA", null, "image/png", 400, 200, "contain", "Chart", "Caption"),
                new ExportBlock.SvgBlock("<svg width=\"10\" height=\"10\"/>", null, 100, 100, "Vector", null),
                new ExportBlock.PageBreakBlock(),
                new ExportBlock.SlideBreakBlock(),
                new ExportBlock.SpeakerNotesBlock("Slide notes block")
            )
        ))
        .build();

    String compact = ExportDocumentJson.serialize(original);
    String pretty = ExportDocumentJson.serialize(original, ExportDocumentJson.SerializeOptions.prettyDefaults());
    assertFalse(compact.contains("\n  \"version\""));
    assertTrue(pretty.contains("\n  \"version\": 1"));

    ExportDocument parsed = ExportDocumentJson.parseOrThrow(pretty);
    assertEquals(original.title(), parsed.title());
    assertEquals(original.subtitle(), parsed.subtitle());
    assertEquals(original.theme(), parsed.theme());
    assertEquals(original.page(), parsed.page());
    assertEquals(1, parsed.sections().size());
    assertEquals(11, parsed.sections().get(0).blocks().size());

    var table = assertInstanceOf(ExportBlock.TableBlock.class, parsed.sections().get(0).blocks().get(5));
    assertTrue(table.rows().get(0).containsKey("notes"));
    assertNull(table.rows().get(0).get("notes"));
    assertEquals(true, table.rows().get(0).get("active"));
    assertEquals(1250000L, table.rows().get(0).get("revenue"));
  }

  @Test
  void encodesBinaryImageBytesOrRejectsWhenDisabled() {
    byte[] sample = new byte[] { 1, 2, 3, 4 };
    ExportDocument doc = ExportDocument.builder("Binary Media")
        .addSection(ExportSection.of("Images", List.of(
            new ExportBlock.ImageBlock(null, sample, "image/png", 10, 10, "contain", "Sample", null)
        )))
        .build();

    String json = ExportDocumentJson.serialize(doc);
    assertTrue(json.contains("\"dataUrl\":\"data:image/png;base64,AQIDBA==\""));
    assertFalse(json.contains("\"bytes\""));

    ExportDocument parsed = ExportDocumentJson.parseOrThrow(json);
    var img = assertInstanceOf(ExportBlock.ImageBlock.class, parsed.sections().get(0).blocks().get(0));
    assertEquals("data:image/png;base64,AQIDBA==", img.dataUrl());

    var noBinaryOpts = new ExportDocumentJson.SerializeOptions(false, false, true);
    ExportValidationException ex = assertThrows(
        ExportValidationException.class,
        () -> ExportDocumentJson.serialize(doc, noBinaryOpts));
    assertEquals("BINARY_MEDIA_NOT_SERIALIZABLE", ex.issues().get(0).code());
    assertEquals("sections[0].blocks[0].bytes", ex.issues().get(0).path());
  }

  @Test
  void reportsMalformedJsonAndSchemaValidationIssuesWithFieldPaths() {
    ExportDocumentJson.ParseResult malformed = ExportDocumentJson.parse("{bad json");
    assertFalse(malformed.valid());
    assertEquals("INVALID_JSON", malformed.issues().get(0).code());
    assertEquals("$", malformed.issues().get(0).path());

    String invalidSchemaJson = """
        {
          "version": 2,
          "title": "Report",
          "theme": { "mode": "neon" },
          "sections": [
            {
              "title": "Bearer supersecret12345",
              "blocks": [
                { "type": "unknownWidget" }
              ]
            }
          ]
        }
        """;
    ExportDocumentJson.ParseResult invalid = ExportDocumentJson.parse(invalidSchemaJson);
    assertFalse(invalid.valid());
    assertTrue(invalid.issues().stream().anyMatch(i -> i.path().equals("version") && i.code().equals("UNSUPPORTED_VERSION")));
    assertTrue(invalid.issues().stream().anyMatch(i -> i.path().equals("theme.mode") && i.code().equals("INVALID_VALUE")));
    assertTrue(invalid.issues().stream().anyMatch(
        i -> i.path().equals("sections[0].title") && i.code().equals("CREDENTIALS_FORBIDDEN")));
    assertTrue(invalid.issues().stream().anyMatch(
        i -> i.path().equals("sections[0].blocks[0].type") && i.code().equals("UNKNOWN_BLOCK_TYPE")));
  }
}
