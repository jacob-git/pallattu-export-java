package dev.pallattu.export.pptx;

import static org.junit.jupiter.api.Assertions.*;

import dev.pallattu.export.core.ExportArtifact;
import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.pptx.PptxTemplateFiller.AppendSlide;
import dev.pallattu.export.pptx.PptxTemplateFiller.FillOptions;
import dev.pallattu.export.pptx.PptxTemplateFiller.ImagePatch;
import dev.pallattu.export.pptx.PptxTemplateFiller.RepeatItem;
import dev.pallattu.export.pptx.PptxTemplateFiller.RepeatSlide;
import dev.pallattu.export.pptx.PptxTemplateFiller.TablePatch;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PptxTemplateFillerTest {
  private static final String PNG_A =
      "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";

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

  @Test
  void blocksZipPathTraversalAndOversizedEntries() {
    byte[] badZip = PptxZipSupport.writeZip(Map.of("../../etc/passwd", "nope".getBytes(StandardCharsets.UTF_8)));
    assertThrows(IllegalArgumentException.class, () -> PptxZipSupport.readZip(badZip));

    byte[] mediumZip = PptxZipSupport.writeZip(Map.of("a.txt", "hello world 1234567890".repeat(20).getBytes(StandardCharsets.UTF_8)));
    assertThrows(IllegalArgumentException.class, () -> PptxZipSupport.readZip(mediumZip, 100, 32));
  }

  @Test
  void fillsSplitRunTokensTablesImagesRepeatsRemovesAndAppendsBrandedSlides() {
    ExportDocument baseDoc = ExportDocument.builder("Corporate Review - {{client.name}}")
        .subtitle("Template Deck")
        .addSection(new ExportSection(
            "reg", "Regional Spotlight: {{region.name}}", null, null, "Spotlight speaker notes",
            List.of(
                ExportBlock.TextBlock.paragraph("Lead: {{region.owner}} | Status: {{quarter}}"),
                new ExportBlock.TableBlock(
                    null,
                    List.of(
                        ExportBlock.TableColumn.of("metric", "Metric", "left", "text"),
                        ExportBlock.TableColumn.of("val", "Value", "left", "text")
                    ),
                    List.of(Map.of("metric", "{{row_placeholder}}", "val", "0")),
                    null
                ),
                new ExportBlock.ImageBlock(null, makePngBytes(400, 200), "image/png", 400, 200, "contain", "ChartPlaceholder", null)
            )
        ))
        .addSection(ExportSection.of("Optional Appendix", List.of(ExportBlock.TextBlock.paragraph("Appendix slide"))))
        .build();

    ExportArtifact base = PptxExporter.export(baseDoc, new PptxExportOptions("16:9", true, true, null, null));
    Map<String, byte[]> entries = PptxZipSupport.readZip(base.bytes());

    // Simulate desktop PowerPoint splitting {{client.name}} across styled <a:r> runs on slide 1
    String s1 = new String(entries.get("ppt/slides/slide1.xml"), StandardCharsets.UTF_8).replace(
        "<a:t>Corporate Review - {{client.name}}</a:t>",
        "<a:t>Corporate Review - </a:t></a:r><a:r><a:rPr lang=\"en-US\" sz=\"3400\" b=\"1\"/><a:t>{{</a:t></a:r><a:r><a:rPr lang=\"en-US\" sz=\"3400\" b=\"1\"/><a:t>client.name</a:t></a:r><a:r><a:rPr lang=\"en-US\" sz=\"3400\" b=\"1\"/><a:t>}}</a:t>"
    );
    entries.put("ppt/slides/slide1.xml", s1.getBytes(StandardCharsets.UTF_8));
    byte[] templateBytes = PptxZipSupport.writeZip(entries);

    var info = PptxTemplateFiller.inspect(templateBytes);
    assertEquals(3, info.slideCount());
    assertEquals(1, info.layoutCount());
    assertTrue(info.placeholders().contains("client.name"));
    assertTrue(info.placeholders().contains("region.name"));
    assertEquals(1, info.slides().get(1).tableCount());
    assertTrue(info.slides().get(1).imageAlts().contains("ChartPlaceholder"));

    ExportArtifact filled = PptxTemplateFiller.fill(
        templateBytes,
        new FillOptions(
            Map.of("client", Map.of("name", "Northwind Traders"), "quarter", "Q4 2026"),
            null,
            null,
            List.of(new RepeatSlide(2, List.of(
                new RepeatItem(
                    Map.of("region", Map.of("name", "North America", "owner", "Alice")),
                    List.of(new TablePatch(null, null, null, List.of("Metric", "Actual"), List.of(
                        List.of("ARR", "$2.4M"),
                        List.of("NRR", "118%")
                    ))),
                    List.of(new ImagePatch(null, null, "ChartPlaceholder", null, makePngBytes(640, 320), "image/png", "NA Chart"))
                ),
                new RepeatItem(
                    Map.of("region", Map.of("name", "EMEA", "owner", "Bob")),
                    List.of(new TablePatch(null, null, null, null, List.of(List.of("ARR", "$1.6M")))),
                    null
                )
            ))),
            List.of(3),
            List.of(
                new AppendSlide(ExportSection.of("Executive Closing", List.of(
                    new ExportBlock.KpiRowBlock(List.of(new ExportBlock.KpiItem("Total ARR", "$4.0M", "+16%", "positive"))),
                    new ExportBlock.ImageBlock(PNG_A, null, "image/png", 120, 60, "contain", "Closing badge", null)
                )), null, null),
                new AppendSlide(ExportSection.of("Inserted Agenda Slide", List.of(
                    ExportBlock.TextBlock.bullets(List.of("Cover", "Regional Performance", "Closing"))
                )), null, 2)
            ),
            "empty",
            null,
            "Northwind Q4 Deck",
            "Analytics Team",
            "northwind-q4-deck",
            null
        )
    );

    assertEquals("northwind-q4-deck.pptx", filled.fileName());
    assertEquals(5, filled.pageCount());

    Map<String, byte[]> outEntries = PptxZipSupport.readZip(filled.bytes());
    String outPres = new String(outEntries.get("ppt/presentation.xml"), StandardCharsets.UTF_8);
    String outPresRels = new String(outEntries.get("ppt/_rels/presentation.xml.rels"), StandardCharsets.UTF_8);
    String outCt = new String(outEntries.get("[Content_Types].xml"), StandardCharsets.UTF_8);
    String appXml = new String(outEntries.get("docProps/app.xml"), StandardCharsets.UTF_8);

    assertTrue(appXml.contains("<Slides>5</Slides>"));
    var sldIds = PptxTemplateXml.readPresentationMeta(outPres, outPresRels).slides();
    assertEquals(5, sldIds.size());
    Set<Integer> uniqueIds = new HashSet<>();
    for (var s : sldIds) {
      assertTrue(uniqueIds.add(s.id()));
      assertTrue(outCt.contains("PartName=\"/" + s.partName() + "\""));
    }

    String outSlide1 = new String(outEntries.get(sldIds.get(0).partName()), StandardCharsets.UTF_8);
    assertTrue(outSlide1.contains("Northwind Traders"));
    assertFalse(outSlide1.contains("{{client.name}}"));

    String outSlide2Agenda = new String(outEntries.get(sldIds.get(1).partName()), StandardCharsets.UTF_8);
    assertTrue(outSlide2Agenda.contains("Inserted Agenda Slide"));
    assertFalse(outSlide2Agenda.contains("<p:bg>"));

    String outSlide3Na = new String(outEntries.get(sldIds.get(2).partName()), StandardCharsets.UTF_8);
    assertTrue(outSlide3Na.contains("Regional Spotlight: North America"));
    assertTrue(outSlide3Na.contains("$2.4M"));
    assertTrue(outSlide3Na.contains("descr=\"NA Chart\""));

    String outSlide4Emea = new String(outEntries.get(sldIds.get(3).partName()), StandardCharsets.UTF_8);
    assertTrue(outSlide4Emea.contains("Regional Spotlight: EMEA"));
    assertTrue(outSlide4Emea.contains("$1.6M"));
    String emeaRels = new String(outEntries.get(PptxTemplateXml.getSlideRelsPath(sldIds.get(3).partName())), StandardCharsets.UTF_8);
    assertFalse(emeaRels.contains("notesSlide"));

    String outSlide5Closing = new String(outEntries.get(sldIds.get(4).partName()), StandardCharsets.UTF_8);
    assertTrue(outSlide5Closing.contains("Executive Closing"));
    assertTrue(outSlide5Closing.contains("Total ARR"));

    assertFalse(outCt.contains("PartName=\"/ppt/slides/slide3.xml\""));
  }
}
