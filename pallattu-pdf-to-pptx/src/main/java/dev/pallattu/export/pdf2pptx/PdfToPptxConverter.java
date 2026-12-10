package dev.pallattu.export.pdf2pptx;

import dev.pallattu.export.core.ExportArtifact;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;

public final class PdfToPptxConverter {
  private PdfToPptxConverter() {}

  public static void validatePdfBytes(byte[] pdfBytes, PdfToPptxOptions options) {
    Objects.requireNonNull(options, "options must not be null");
    if (pdfBytes == null || pdfBytes.length == 0) {
      throw new IllegalArgumentException("PDF input must not be empty.");
    }
    if (pdfBytes.length > options.maxPdfBytes()) {
      throw new IllegalArgumentException(
          "PDF size (" + pdfBytes.length + " bytes) exceeds maxPdfBytes (" + options.maxPdfBytes() + ")."
      );
    }
    int prefixLen = Math.min(1024, pdfBytes.length);
    String head = new String(pdfBytes, 0, prefixLen, StandardCharsets.ISO_8859_1);
    if (!head.contains("%PDF-")) {
      throw new IllegalArgumentException("Input bytes do not contain a valid %PDF- signature.");
    }
  }

  public static int inspectPageCount(byte[] pdfBytes, PdfToPptxOptions options) throws IOException {
    validatePdfBytes(pdfBytes, options);
    try (PDDocument document = Loader.loadPDF(pdfBytes)) {
      int count = document.getNumberOfPages();
      if (count > options.maxPages()) {
        throw new IllegalArgumentException(
            "PDF page count (" + count + ") exceeds maxPages (" + options.maxPages() + ")."
        );
      }
      return count;
    }
  }

  public static ExportArtifact convert(byte[] pdfBytes, PdfToPptxOptions options) throws IOException {
    inspectPageCount(pdfBytes, options);
    throw new UnsupportedOperationException(
        "Full PDF-to-PPTX slide generation is scheduled for Milestone J4 after J2 PPTX writer lands."
    );
  }
}
