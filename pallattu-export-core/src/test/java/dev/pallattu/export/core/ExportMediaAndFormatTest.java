package dev.pallattu.export.core;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

class ExportMediaAndFormatTest {
  private static final String PNG_1X1 =
      "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=";

  @Test
  void resolvesLightAndDarkThemesAndNormalizesHexColors() {
    assertEquals("2563EB", ExportResolvedTheme.normalizeHexColor("#2563eb", "000000"));
    assertEquals("AABBCC", ExportResolvedTheme.normalizeHexColor("#abc", "000000"));
    assertEquals("FFFFFF", ExportResolvedTheme.normalizeHexColor("zzz", "FFFFFF"));

    ExportResolvedTheme dark = ExportResolvedTheme.resolve(
        new ExportTheme("dark", "'Inter', Arial, sans-serif", "#10b981", null, null, null, null)
    );
    assertTrue(dark.dark());
    assertEquals("Inter", dark.fontFamily());
    assertEquals("10B981", dark.accent());
    assertEquals("0F172A", dark.background());
  }

  @Test
  void formatsTableValuesAndBuildsSafeFileNames() {
    assertEquals("$2,400,000", ExportValueFormatter.formatTableCellValue(2400000, "currency", "en-US"));
    assertEquals("14%", ExportValueFormatter.formatTableCellValue(0.14, "percent", "en-US"));
    assertEquals("Yes", ExportValueFormatter.formatTableCellValue(true, "text", "en-US"));
    assertEquals("quarterly-pack.pptx", ExportValueFormatter.defaultFileName("Quarterly Pack!", "pptx", null));
    assertEquals("custom-name.pdf", ExportValueFormatter.defaultFileName("Ignored", "pdf", "custom-name"));
  }

  @Test
  void decodesDataUrlsAndReadsPngAndJpegDimensions() {
    var parsed = ExportMediaSupport.parseImageDataUrl(PNG_1X1);
    assertNotNull(parsed);
    assertEquals("image/png", parsed.mimeType());
    var dims = ExportMediaSupport.readImageDimensions(parsed.bytes(), parsed.mimeType());
    assertNotNull(dims);
    assertEquals(1, dims.width());
    assertEquals(1, dims.height());

    byte[] jpeg = ByteBuffer.allocate(25)
        .putShort((short) 0xFFD8)
        .putShort((short) 0xFFC0)
        .putShort((short) 17)
        .put((byte) 8)
        .putShort((short) 480)
        .putShort((short) 800)
        .put(new byte[12])
        .putShort((short) 0xFFD9)
        .array();
    var jpegDims = ExportMediaSupport.readImageDimensions(jpeg, "image/jpeg");
    assertNotNull(jpegDims);
    assertEquals(800, jpegDims.width());
    assertEquals(480, jpegDims.height());
  }
}
