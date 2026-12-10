package dev.pallattu.export.pdf;

import static org.junit.jupiter.api.Assertions.*;

import dev.pallattu.export.core.ExportArtifact;
import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportPageSettings;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.core.ExportTemplateRenderer;
import dev.pallattu.export.core.ExportTheme;
import dev.pallattu.export.core.ExportValidationException;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import org.junit.jupiter.api.Test;

class PdfExporterTest {
  private static void writePngChunk(ByteArrayOutputStream out, String type, byte[] data) {
    byte[] typeBytes = type.getBytes(StandardCharsets.ISO_8859_1);
    byte[] lenBytes = ByteBuffer.allocate(4).putInt(data.length).array();
    CRC32 crc = new CRC32();
    crc.update(typeBytes);
    crc.update(data);
    byte[] crcBytes = ByteBuffer.allocate(4).putInt((int) crc.getValue()).array();
    out.writeBytes(lenBytes);
    out.writeBytes(typeBytes);
    out.writeBytes(data);
    out.writeBytes(crcBytes);
  }

  private static byte[] makeValidPng(int colorType, byte[] rawScanlines) {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.writeBytes(new byte[] { (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A });
    byte[] ihdr = ByteBuffer.allocate(13)
        .putInt(2)
        .putInt(2)
        .put((byte) 8)
        .put((byte) colorType)
        .put((byte) 0)
        .put((byte) 0)
        .put((byte) 0)
        .array();
    writePngChunk(out, "IHDR", ihdr);

    Deflater def = new Deflater();
    def.setInput(rawScanlines);
    def.finish();
    ByteArrayOutputStream idat = new ByteArrayOutputStream();
    byte[] buf = new byte[256];
    while (!def.finished()) {
      int n = def.deflate(buf);
      idat.write(buf, 0, n);
    }
    def.end();
    writePngChunk(out, "IDAT", idat.toByteArray());
    writePngChunk(out, "IEND", new byte[0]);
    return out.toByteArray();
  }

  private static byte[] makeJpegBytes(int width, int height) {
    return ByteBuffer.allocate(25)
        .putShort((short) 0xFFD8)
        .putShort((short) 0xFFC0)
        .putShort((short) 17)
        .put((byte) 8)
        .putShort((short) height)
        .putShort((short) width)
        .put((byte) 3)
        .put(new byte[11])
        .putShort((short) 0xFFD9)
        .array();
  }

  @Test
  void rejectsInvalidDocumentCleanly() {
    ExportDocument invalid = new ExportDocument(1, null, "", null, null, null, null, null, null, List.of(), null);
    assertThrows(ExportValidationException.class, () -> PdfExporter.export(invalid));
  }

  @Test
  void buildsMultiPagePdfWithExactXrefOffsetsOutlinesTablesAndWinAnsiEscaping() {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (int i = 1; i <= 32; i++) {
      rows.add(Map.of("region", "Region " + i + " (West)", "revenue", 50000 * i));
    }

    ExportDocument doc = ExportDocument.builder("Quarterly Financial Report (€ / Q4)")
        .subtitle("Consolidated Results • 2026")
        .author("Treasury Team")
        .createdAt("2026-12-09T20:00:00Z")
        .theme(ExportTheme.dark())
        .page(new ExportPageSettings("a4", "landscape", "16:9", null, true, true, "Header Note", "Confidential"))
        .addSection(ExportSection.of("Highlights", List.of(
            new ExportBlock.HeadingBlock(1, "Summary"),
            ExportBlock.TextBlock.bullets(List.of("ARR rose 19%", "Margins expanded 180 bps")),
            ExportBlock.TextBlock.callout("Exceeded Q4 plan across all regions.", "positive"),
            new ExportBlock.KpiRowBlock(List.of(
                new ExportBlock.KpiItem("Revenue", "$4.2M", "+14%", "positive"),
                new ExportBlock.KpiItem("NRR", "114%", "+2 pts", "positive")
            ))
        )))
        .addSection(ExportSection.of("Regional Split", List.of(
            new ExportBlock.TableBlock(
                "Revenue Table",
                List.of(
                    ExportBlock.TableColumn.of("region", "Region", "left", "text"),
                    ExportBlock.TableColumn.of("revenue", "Revenue", "right", "currency")
                ),
                rows,
                Map.of("region", "Total", "revenue", 26400000)
            )
        )))
        .build();

    ExportArtifact artifact = PdfExporter.export(doc, new PdfExportOptions("a4", "landscape", true, true, "financial-q4"));
    assertEquals("pdf", artifact.format());
    assertEquals("application/pdf", artifact.mimeType());
    assertEquals("financial-q4.pdf", artifact.fileName());
    assertTrue(artifact.pageCount() >= 2);

    String latin1 = new String(artifact.bytes(), StandardCharsets.ISO_8859_1);
    assertTrue(latin1.startsWith("%PDF-1.4\n"));
    assertTrue(latin1.trim().endsWith("%%EOF"));
    assertTrue(latin1.contains("/Type /Outlines"));
    assertTrue(latin1.contains("Page 1 of " + artifact.pageCount()));
    assertTrue(latin1.contains("\\200")); // Euro WinAnsi octal escape
    assertTrue(latin1.contains("\\225")); // Bullet WinAnsi octal escape

    // Verify exact startxref and every object byte offset in xref
    Matcher startM = Pattern.compile("startxref\\n(\\d+)\\n%%EOF").matcher(latin1);
    assertTrue(startM.find());
    int xrefOffset = Integer.parseInt(startM.group(1));
    assertTrue(latin1.startsWith("xref\n", xrefOffset));

    String xrefSection = latin1.substring(xrefOffset);
    Matcher entryM = Pattern.compile("(\\d{10}) 00000 n ").matcher(xrefSection);
    int objCount = 0;
    while (entryM.find()) {
      objCount++;
      int off = Integer.parseInt(entryM.group(1));
      assertTrue(latin1.startsWith(objCount + " 0 obj\n", off), "Bad xref offset for object " + objCount);
    }
    assertTrue(objCount >= 6);
  }

  @Test
  void embedsRgbaPngWithSmaskRgbPngAndJpegImages() {
    // 2x2 RGBA PNG with filter byte 0 per row and partial alpha (128) -> triggers /SMask
    byte[] rgbaScanlines = new byte[] {
        0, (byte) 255, 0, 0, (byte) 255,   0, (byte) 255, 0, (byte) 128,
        0, 0, 0, (byte) 255, (byte) 255,   (byte) 255, (byte) 255, 0, (byte) 200
    };
    byte[] rgbaPng = makeValidPng(6, rgbaScanlines);

    // 2x2 RGB PNG (filter byte 0 per row) -> direct /FlateDecode
    byte[] rgbScanlines = new byte[] {
        0, 10, 20, 30, 40, 50, 60,
        0, 70, 80, 90, 100, 110, 120
    };
    byte[] rgbPng = makeValidPng(2, rgbScanlines);

    ExportDocument doc = ExportDocument.builder("Media Test")
        .addSection(ExportSection.of("Charts", List.of(
            new ExportBlock.ImageBlock(null, rgbaPng, "image/png", 200, 100, "contain", "Transparent chart", null),
            new ExportBlock.ImageBlock(null, rgbPng, "image/png", 200, 100, "contain", "Opaque RGB chart", null),
            new ExportBlock.ImageBlock(null, makeJpegBytes(320, 180), "image/jpeg", 320, 180, "contain", "JPEG snapshot", "Caption text")
        )))
        .build();

    ExportArtifact artifact = PdfExporter.export(doc);
    String latin1 = new String(artifact.bytes(), StandardCharsets.ISO_8859_1);
    assertTrue(latin1.contains("/SMask "));
    assertTrue(latin1.contains("/Filter /FlateDecode"));
    assertTrue(latin1.contains("/Filter /DCTDecode"));
    assertTrue(latin1.contains("Caption text"));
  }

  @Test
  void composesAccessibleSanitizedPrintHtml() {
    ExportDocument doc = ExportDocument.builder("Print HTML Check")
        .theme(ExportTheme.light())
        .page(new ExportPageSettings("letter", "portrait", "16:9", null, true, false, "Top Bar", "Bottom Bar"))
        .addSection(ExportSection.of("Report", List.of(
            new ExportBlock.SvgBlock("<svg onload=\"alert(1)\"><script>evil()</script><rect width=\"10\" height=\"10\"/></svg>", null, 100, 40, "Safe chart", null),
            new ExportBlock.TableBlock(
                "Stats",
                List.of(ExportBlock.TableColumn.of("k", "Metric", "left", "text")),
                List.of(Map.of("k", "Users")),
                Map.of("k", "All")
            )
        )))
        .build();

    String html = PdfExporter.buildPrintHtml(doc);
    assertTrue(html.contains("@page { size: letter portrait;"));
    assertTrue(html.contains("print-color-adjust: exact"));
    assertTrue(html.contains("<thead class=\"pe-repeat-head\">"));
    assertTrue(html.contains("<tfoot>"));
    assertFalse(html.contains("<script"));
    assertFalse(html.contains("onload="));
    assertTrue(html.contains("aria-label=\"Safe chart\""));
  }

  @Test
  void rendersJsonTemplateEndToEndToValidPdf() {
    String templateJson = """
        {
          "version": 1,
          "title": "{{reportName}}",
          "sections": [
            {
              "title": "Monthly Breakdown",
              "blocks": [
                {
                  "type": "table",
                  "columns": [
                    { "key": "month", "label": "Month", "align": "left", "format": "text" },
                    { "key": "revenue", "label": "Revenue", "align": "right", "format": "currency" }
                  ],
                  "rows": [],
                  "rowsBinding": "rows"
                }
              ]
            }
          ]
        }
        """;

    ExportDocument doc = ExportTemplateRenderer.renderFromJson(templateJson, Map.of(
        "reportName", "Scheduled Revenue PDF",
        "rows", List.of(Map.of("month", "December", "revenue", 920000))
    ));
    ExportArtifact pdf = PdfExporter.export(doc);
    String latin1 = new String(pdf.bytes(), StandardCharsets.ISO_8859_1);
    assertTrue(latin1.startsWith("%PDF-1.4"));
    assertTrue(latin1.contains("Scheduled Revenue PDF"));
    assertTrue(latin1.contains("December"));
  }
}
