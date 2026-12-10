package dev.pallattu.export.pptx;

import static org.junit.jupiter.api.Assertions.*;

import dev.pallattu.export.core.ExportArtifact;
import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportPageSettings;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.core.ExportTemplateRenderer;
import dev.pallattu.export.core.ExportTheme;
import dev.pallattu.export.core.ExportValidationException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PptxExporterTest {
  private static byte[] makePngBytes(int width, int height) {
    return ByteBuffer.allocate(29)
        .put(new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A })
        .putInt(13)
        .put(new byte[] { 0x49, 0x48, 0x44, 0x52 })
        .putInt(width)
        .putInt(height)
        .put(new byte[] { 8, 2, 0, 0, 0 })
        .array();
  }

  private static byte[] makeJpegBytes(int width, int height) {
    return ByteBuffer.allocate(25)
        .putShort((short) 0xFFD8)
        .putShort((short) 0xFFC0)
        .putShort((short) 17)
        .put((byte) 8)
        .putShort((short) height)
        .putShort((short) width)
        .put(new byte[12])
        .putShort((short) 0xFFD9)
        .array();
  }

  @Test
  void rejectsInvalidDocumentsCleanly() {
    ExportDocument invalid = new ExportDocument(1, null, "", null, null, null, null, null, null, List.of(), null);
    assertThrows(ExportValidationException.class, () -> PptxExporter.export(invalid));
  }

  @Test
  void buildsMultiSlideOoxmlDeckWithCoverKpisPaginatedTableMediaNotesAndXmlSanitization() {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (int i = 1; i <= 25; i++) {
      rows.add(Map.of("region", "Region " + i, "revenue", 100000 * i));
    }

    ExportDocument doc = ExportDocument.builder("Quarterly Operating Review\u0007")
        .subtitle("Q4 Summary & Regional Breakdown")
        .author("Finance Analytics")
        .createdAt("2026-12-09T20:00:00Z")
        .theme(ExportTheme.dark())
        .page(new ExportPageSettings("letter", "landscape", "16:9", null, true, true, null, "Confidential"))
        .speakerNotes("Opening deck notes")
        .addSection(ExportSection.of("Executive Highlights", List.of(
            new ExportBlock.HeadingBlock(1, "Performance Summary"),
            ExportBlock.TextBlock.bullets(List.of("Enterprise ARR grew 19%", "Net retention hit 114%")),
            ExportBlock.TextBlock.callout("All operating units beat target.", "positive"),
            new ExportBlock.KpiRowBlock(List.of(
                new ExportBlock.KpiItem("Revenue", "$4.2M", "+14%", "positive"),
                new ExportBlock.KpiItem("Margin", "71.4%", "+1.8 pts", "positive")
            ))
        )))
        .addSection(new ExportSection(
            "reg-table", "Regional Revenue", null, null, "Discuss top 5 regions",
            List.of(new ExportBlock.TableBlock(
                "Revenue by Region",
                List.of(
                    ExportBlock.TableColumn.of("region", "Region", "left", "text"),
                    ExportBlock.TableColumn.of("revenue", "Revenue", "right", "currency")
                ),
                rows,
                Map.of("region", "Total", "revenue", 32500000)
            ))
        ))
        .addSection(ExportSection.of("Charts", List.of(
            new ExportBlock.ImageBlock(null, makePngBytes(800, 420), "image/png", 800, 420, "contain", "PNG Revenue Chart", "Quarterly bar chart"),
            new ExportBlock.ImageBlock(null, makeJpegBytes(640, 360), "image/jpeg", 640, 360, "contain", "JPEG Regional Chart", null),
            new ExportBlock.SvgBlock("<svg/>", null, 300, 120, "Fallback SVG", null)
        )))
        .build();

    ExportArtifact artifact = PptxExporter.export(doc, new PptxExportOptions("16:9", true, true, null, "q4-review"));
    assertEquals("pptx", artifact.format());
    assertEquals("q4-review.pptx", artifact.fileName());
    assertEquals(0x50, artifact.bytes()[0]);
    assertEquals(0x4B, artifact.bytes()[1]);
    assertTrue(artifact.pageCount() >= 5);

    Map<String, byte[]> files = PptxZipSupport.readZip(artifact.bytes());
    assertTrue(files.containsKey("[Content_Types].xml"));
    assertTrue(files.containsKey("ppt/presentation.xml"));
    assertTrue(files.containsKey("ppt/media/image1.png"));
    assertTrue(files.containsKey("ppt/media/image2.jpeg"));
    assertTrue(files.containsKey("ppt/notesSlides/notesSlide1.xml"));

    String slide1 = new String(files.get("ppt/slides/slide1.xml"), StandardCharsets.UTF_8);
    assertFalse(slide1.contains("\u0007"));
    assertTrue(slide1.contains("Quarterly Operating Review"));

    String appXml = new String(files.get("docProps/app.xml"), StandardCharsets.UTF_8);
    assertTrue(appXml.contains("<Slides>" + artifact.pageCount() + "</Slides>"));

    String slide2 = new String(files.get("ppt/slides/slide2.xml"), StandardCharsets.UTF_8);
    assertTrue(slide2.contains("Enterprise ARR grew 19%"));
    assertTrue(slide2.contains("Confidential"));

    String slide3 = new String(files.get("ppt/slides/slide3.xml"), StandardCharsets.UTF_8);
    assertTrue(slide3.contains("<a:tbl>"));
    assertTrue(slide3.contains("Region 1"));
  }

  @Test
  void fitsUntitledSoloImageFullSlideForVisualConversion() {
    ExportDocument doc = ExportDocument.builder("Visual Slide Test")
        .addSection(new ExportSection(
            "p1", null, null, null, "Page 1 notes",
            List.of(new ExportBlock.ImageBlock(null, makePngBytes(1200, 900), "image/png", 1200, 900, "contain", "Page 1", null))
        ))
        .build();

    ExportArtifact artifact = PptxExporter.export(doc, new PptxExportOptions("16:9", false, true, null, null));
    assertEquals(1, artifact.pageCount());
    Map<String, byte[]> files = PptxZipSupport.readZip(artifact.bytes());
    String slide1 = new String(files.get("ppt/slides/slide1.xml"), StandardCharsets.UTF_8);
    assertTrue(slide1.contains("descr=\"Page 1\""));
    var m = java.util.regex.Pattern.compile("<p:pic>[\\s\\S]*?<a:ext cx=\"(\\d+)\" cy=\"(\\d+)\"/>").matcher(slide1);
    assertTrue(m.find());
    assertTrue(Integer.parseInt(m.group(2)) > 4_500_000);
  }

  @Test
  void rendersJsonTemplateEndToEndToValidPptx() {
    String templateJson = """
        {
          "version": 1,
          "title": "{{deckTitle}}",
          "sections": [
            {
              "title": "Highlights",
              "blocks": [
                {
                  "type": "kpiRow",
                  "items": [],
                  "itemsBinding": "metrics"
                }
              ]
            }
          ]
        }
        """;

    ExportDocument doc = ExportTemplateRenderer.renderFromJson(templateJson, Map.of(
        "deckTitle", "Scheduled Executive Deck",
        "metrics", List.of(Map.of("label", "MRR", "value", "$680K", "tone", "positive"))
    ));
    ExportArtifact pptx = PptxExporter.export(doc);
    Map<String, byte[]> files = PptxZipSupport.readZip(pptx.bytes());
    String slide2 = new String(files.get("ppt/slides/slide2.xml"), StandardCharsets.UTF_8);
    assertTrue(slide2.contains("$680K"));
  }
}
