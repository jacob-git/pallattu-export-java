package dev.pallattu.export.pdf2pptx;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;

class PdfToPptxConverterTest {
  @Test
  void enforcesPdfSignatureCapsAndInspectsPagesWithPdfBox() throws IOException {
    PdfToPptxOptions opts = PdfToPptxOptions.defaults();
    assertThrows(
        IllegalArgumentException.class,
        () -> PdfToPptxConverter.validatePdfBytes("<html>nope</html>".getBytes(StandardCharsets.UTF_8), opts)
    );

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (PDDocument doc = new PDDocument()) {
      doc.addPage(new PDPage());
      doc.addPage(new PDPage());
      doc.save(out);
    }
    byte[] twoPagePdf = out.toByteArray();

    assertEquals(2, PdfToPptxConverter.inspectPageCount(twoPagePdf, opts));
    PdfToPptxOptions strictCap = new PdfToPptxOptions(PdfToPptxMode.VISUAL, 150, 1024 * 1024, 1, true, null);
    assertThrows(IllegalArgumentException.class, () -> PdfToPptxConverter.inspectPageCount(twoPagePdf, strictCap));
    assertThrows(UnsupportedOperationException.class, () -> PdfToPptxConverter.convert(twoPagePdf, opts));
  }
}
