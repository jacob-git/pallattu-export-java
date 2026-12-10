package dev.pallattu.export.pdf;

import dev.pallattu.export.core.ExportMediaSupport;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

final class PdfCore {
  private static final byte[] PDF_HEADER = {
      0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34, 0x0A,
      0x25, (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, 0x0A
  };

  sealed interface PdfImageData permits JpegImage, PngDirectImage, RawRgbImage {}

  record JpegImage(int width, int height, String colorSpace, byte[] bytes) implements PdfImageData {}

  record PngDirectImage(int width, int height, int colors, byte[] indexedPalette, byte[] idatBytes) implements PdfImageData {}

  record RawRgbImage(int width, int height, byte[] rgbBytes, byte[] alphaBytes) implements PdfImageData {}

  private record ParsedPng(int width, int height, int bitDepth, int colorType, int interlace, byte[] palette, byte[] idatBytes) {}

  private record PdfObject(int id, List<byte[]> chunks) {}

  private PdfCore() {}

  static byte[] latin1(String s) {
    return s.getBytes(StandardCharsets.ISO_8859_1);
  }

  static String hexToPdfRgb(String hex) {
    String clean = hex == null ? "000000" : hex.replace("#", "").trim();
    if (clean.length() < 6) clean = "000000";
    double r = Integer.parseInt(clean.substring(0, 2), 16) / 255.0;
    double g = Integer.parseInt(clean.substring(2, 4), 16) / 255.0;
    double b = Integer.parseInt(clean.substring(4, 6), 16) / 255.0;
    return String.format(Locale.ROOT, "%.3f %.3f %.3f", r, g, b);
  }

  static String escapePdfString(String text) {
    if (text == null || text.isEmpty()) return "";
    StringBuilder out = new StringBuilder(text.length() + 8);
    for (int i = 0; i < text.length(); i++) {
      int code = text.charAt(i);
      switch (code) {
        case 0x20AC -> out.append("\\200");
        case 0x2018, 0x2019 -> out.append('\'');
        case 0x201C, 0x201D -> out.append('"');
        case 0x2022 -> out.append("\\225");
        case 0x2013 -> out.append("\\226");
        case 0x2014 -> out.append('-');
        case 0x2026 -> out.append("...");
        case 0x00A0 -> out.append(' ');
        case 0x5C -> out.append("\\\\");
        case 0x28 -> out.append("\\(");
        case 0x29 -> out.append("\\)");
        default -> {
          if (code >= 0x20 && code <= 0x7E) {
            out.append((char) code);
          } else if (code >= 0xA1 && code <= 0xFF) {
            out.append('\\').append(String.format(Locale.ROOT, "%03o", code));
          } else if (code == 0x09) {
            out.append(' ');
          } else if (code >= 0x20) {
            out.append('?');
          }
        }
      }
    }
    return out.toString();
  }

  static double measureTextWidthPt(String text, double fontSizePt, boolean bold) {
    if (text == null || text.isEmpty()) return 0.0;
    double units = 0.0;
    for (int i = 0; i < text.length(); i++) {
      char ch = text.charAt(i);
      if (ch == ' ' || "ijlI1.,:;'\"!|".indexOf(ch) >= 0) units += 0.28;
      else if ("ftkr()[]{}".indexOf(ch) >= 0) units += 0.34;
      else if ("mwMW@#%&".indexOf(ch) >= 0) units += 0.82;
      else if (ch >= 'A' && ch <= 'Z') units += 0.68;
      else if (ch >= '0' && ch <= '9') units += 0.56;
      else units += 0.52;
    }
    return units * fontSizePt * (bold ? 1.06 : 1.0);
  }

  static List<String> wrapPdfText(String text, double maxWidthPt, double fontSizePt, boolean bold) {
    List<String> lines = new ArrayList<>();
    String safe = text == null ? "" : text;
    for (String para : safe.split("\\r?\\n", -1)) {
      String trimmed = para.trim();
      if (trimmed.isEmpty()) {
        lines.add("");
        continue;
      }
      StringBuilder cur = new StringBuilder();
      for (String word : trimmed.split("\\s+")) {
        String candidate = cur.isEmpty() ? word : cur + " " + word;
        if (measureTextWidthPt(candidate, fontSizePt, bold) <= maxWidthPt || cur.isEmpty()) {
          cur.setLength(0);
          cur.append(candidate);
        } else {
          lines.add(cur.toString());
          cur.setLength(0);
          cur.append(word);
        }
      }
      if (!cur.isEmpty()) lines.add(cur.toString());
    }
    if (lines.isEmpty()) lines.add("");
    return lines;
  }

  private static ParsedPng parsePng(byte[] b) {
    if (b == null || b.length < 33) return null;
    if ((b[0] & 0xFF) != 0x89 || b[1] != 'P' || b[2] != 'N' || b[3] != 'G'
        || b[4] != 0x0D || b[5] != 0x0A || b[6] != 0x1A || b[7] != 0x0A) {
      return null;
    }
    int pos = 8;
    int width = 0;
    int height = 0;
    int bitDepth = 0;
    int colorType = -1;
    int interlace = 0;
    byte[] palette = null;
    ByteArrayOutputStream idat = new ByteArrayOutputStream();

    while (pos + 12 <= b.length) {
      int len = readUint32BE(b, pos);
      if (len < 0 || pos + 12 + len > b.length) break;
      String type = new String(b, pos + 4, 4, StandardCharsets.ISO_8859_1);
      int start = pos + 8;
      if ("IHDR".equals(type) && len >= 13) {
        width = readUint32BE(b, start);
        height = readUint32BE(b, start + 4);
        bitDepth = b[start + 8] & 0xFF;
        colorType = b[start + 9] & 0xFF;
        interlace = b[start + 12] & 0xFF;
      } else if ("PLTE".equals(type) && len > 0 && len % 3 == 0) {
        palette = new byte[len];
        System.arraycopy(b, start, palette, 0, len);
      } else if ("IDAT".equals(type) && len > 0) {
        idat.write(b, start, len);
      } else if ("IEND".equals(type)) {
        break;
      }
      pos = start + len + 4;
    }

    if (width <= 0 || height <= 0 || idat.size() == 0) return null;
    return new ParsedPng(width, height, bitDepth, colorType, interlace, palette, idat.toByteArray());
  }

  private static int detectJpegComponents(byte[] b) {
    int pos = 2;
    while (pos + 4 < b.length) {
      if ((b[pos] & 0xFF) != 0xFF) { pos++; continue; }
      while (pos < b.length && (b[pos] & 0xFF) == 0xFF) pos++;
      if (pos >= b.length) break;
      int marker = b[pos++] & 0xFF;
      if (marker == 0xD9 || marker == 0xDA) break;
      if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) continue;
      if (pos + 2 > b.length) break;
      int len = ((b[pos] & 0xFF) << 8) | (b[pos + 1] & 0xFF);
      boolean isSof = (marker >= 0xC0 && marker <= 0xC3) || (marker >= 0xC5 && marker <= 0xC7)
          || (marker >= 0xC9 && marker <= 0xCB) || (marker >= 0xCD && marker <= 0xCF);
      if (isSof && pos + 8 < b.length) {
        return b[pos + 7] & 0xFF;
      }
      if (len < 2) break;
      pos += len;
    }
    return 3;
  }

  static PdfImageData preparePdfImage(byte[] bytes, String mimeType) {
    if (bytes == null || bytes.length == 0) return null;
    if ("image/jpeg".equals(mimeType)) {
      var dims = ExportMediaSupport.readImageDimensions(bytes, "image/jpeg");
      if (dims == null) return null;
      int comps = detectJpegComponents(bytes);
      return new JpegImage(dims.width(), dims.height(), comps == 1 ? "DeviceGray" : "DeviceRGB", bytes);
    }

    ParsedPng png = parsePng(bytes);
    if (png == null || png.bitDepth() != 8 || png.interlace() != 0) return null;
    if (png.colorType() == 0 || png.colorType() == 2) {
      return new PngDirectImage(png.width(), png.height(), png.colorType() == 0 ? 1 : 3, null, png.idatBytes());
    }
    if (png.colorType() == 3 && png.palette() != null) {
      return new PngDirectImage(png.width(), png.height(), 1, png.palette(), png.idatBytes());
    }
    if (png.colorType() != 4 && png.colorType() != 6) return null;

    byte[] raw = inflateZlib(png.idatBytes());
    if (raw == null) return null;
    int bpp = png.colorType() == 6 ? 4 : 2;
    int rowLen = png.width() * bpp;
    if (raw.length < png.height() * (rowLen + 1)) return null;

    byte[] unfiltered = new byte[png.height() * rowLen];
    for (int y = 0; y < png.height(); y++) {
      int srcRow = y * (rowLen + 1);
      int dstRow = y * rowLen;
      int filter = raw[srcRow] & 0xFF;
      for (int x = 0; x < rowLen; x++) {
        int val = raw[srcRow + 1 + x] & 0xFF;
        int left = x >= bpp ? unfiltered[dstRow + x - bpp] & 0xFF : 0;
        int up = y > 0 ? unfiltered[dstRow - rowLen + x] & 0xFF : 0;
        int upLeft = (y > 0 && x >= bpp) ? unfiltered[dstRow - rowLen + x - bpp] & 0xFF : 0;
        int recon = switch (filter) {
          case 1 -> (val + left) & 0xFF;
          case 2 -> (val + up) & 0xFF;
          case 3 -> (val + ((left + up) >>> 1)) & 0xFF;
          case 4 -> (val + paeth(left, up, upLeft)) & 0xFF;
          default -> val;
        };
        unfiltered[dstRow + x] = (byte) recon;
      }
    }

    int pixels = png.width() * png.height();
    byte[] rgb = new byte[pixels * 3];
    byte[] alpha = new byte[pixels];
    boolean hasTransparency = false;

    for (int i = 0; i < pixels; i++) {
      if (png.colorType() == 6) {
        rgb[i * 3] = unfiltered[i * 4];
        rgb[i * 3 + 1] = unfiltered[i * 4 + 1];
        rgb[i * 3 + 2] = unfiltered[i * 4 + 2];
        int a = unfiltered[i * 4 + 3] & 0xFF;
        alpha[i] = (byte) a;
        if (a < 255) hasTransparency = true;
      } else {
        byte g = unfiltered[i * 2];
        int a = unfiltered[i * 2 + 1] & 0xFF;
        rgb[i * 3] = g;
        rgb[i * 3 + 1] = g;
        rgb[i * 3 + 2] = g;
        alpha[i] = (byte) a;
        if (a < 255) hasTransparency = true;
      }
    }
    return new RawRgbImage(png.width(), png.height(), rgb, hasTransparency ? alpha : null);
  }

  private static int paeth(int a, int b, int c) {
    int p = a + b - c;
    int pa = Math.abs(p - a);
    int pb = Math.abs(p - b);
    int pc = Math.abs(p - c);
    if (pa <= pb && pa <= pc) return a;
    return pb <= pc ? b : c;
  }

  private static byte[] inflateZlib(byte[] compressed) {
    Inflater inflater = new Inflater();
    try {
      inflater.setInput(compressed);
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      while (!inflater.finished()) {
        int n = inflater.inflate(buf);
        if (n == 0) {
          if (inflater.needsInput() || inflater.needsDictionary()) break;
        } else {
          out.write(buf, 0, n);
        }
      }
      return out.toByteArray();
    } catch (DataFormatException ex) {
      return null;
    } finally {
      inflater.end();
    }
  }

  private static int readUint32BE(byte[] b, int off) {
    return ((b[off] & 0xFF) << 24)
        | ((b[off + 1] & 0xFF) << 16)
        | ((b[off + 2] & 0xFF) << 8)
        | (b[off + 3] & 0xFF);
  }

  static final class PdfDocumentWriter {
    private final List<PdfObject> objects = new ArrayList<>();
    private int nextId = 1;

    int allocId() {
      return nextId++;
    }

    void addTextObject(int id, String body) {
      objects.add(new PdfObject(id, List.of(latin1(body))));
    }

    void addStreamObject(int id, String dictEntries, byte[] streamData) {
      byte[] header = latin1("<< " + dictEntries + " /Length " + streamData.length + " >>\nstream\n");
      byte[] footer = latin1("\nendstream");
      objects.add(new PdfObject(id, List.of(header, streamData, footer)));
    }

    int registerImage(PdfImageData image) {
      int imgId = allocId();
      if (image instanceof JpegImage jpeg) {
        addStreamObject(
            imgId,
            "/Type /XObject /Subtype /Image /Width " + jpeg.width() + " /Height " + jpeg.height()
                + " /ColorSpace /" + jpeg.colorSpace() + " /BitsPerComponent 8 /Filter /DCTDecode",
            jpeg.bytes()
        );
        return imgId;
      }
      if (image instanceof PngDirectImage png) {
        String colorSpace = png.colors() == 1 ? "/DeviceGray" : "/DeviceRGB";
        if (png.indexedPalette() != null) {
          int palId = allocId();
          addStreamObject(palId, "", png.indexedPalette());
          int hival = Math.max(0, png.indexedPalette().length / 3 - 1);
          colorSpace = "[/Indexed /DeviceRGB " + hival + " " + palId + " 0 R]";
        }
        addStreamObject(
            imgId,
            "/Type /XObject /Subtype /Image /Width " + png.width() + " /Height " + png.height()
                + " /ColorSpace " + colorSpace + " /BitsPerComponent 8 /Filter /FlateDecode /DecodeParms << /Predictor 15 /Colors "
                + png.colors() + " /BitsPerComponent 8 /Columns " + png.width() + " >>",
            png.idatBytes()
        );
        return imgId;
      }
      RawRgbImage raw = (RawRgbImage) image;
      String smaskEntry = "";
      if (raw.alphaBytes() != null) {
        int smaskId = allocId();
        addStreamObject(
            smaskId,
            "/Type /XObject /Subtype /Image /Width " + raw.width() + " /Height " + raw.height()
                + " /ColorSpace /DeviceGray /BitsPerComponent 8",
            raw.alphaBytes()
        );
        smaskEntry = " /SMask " + smaskId + " 0 R";
      }
      addStreamObject(
          imgId,
          "/Type /XObject /Subtype /Image /Width " + raw.width() + " /Height " + raw.height()
              + " /ColorSpace /DeviceRGB /BitsPerComponent 8" + smaskEntry,
          raw.rgbBytes()
      );
      return imgId;
    }

    byte[] finish(int rootId, int infoId) {
      List<PdfObject> sorted = new ArrayList<>(objects);
      sorted.sort(Comparator.comparingInt(PdfObject::id));
      int maxId = sorted.isEmpty() ? 0 : sorted.get(sorted.size() - 1).id();

      ByteArrayOutputStream out = new ByteArrayOutputStream();
      Map<Integer, Integer> offsets = new HashMap<>();

      try {
        out.write(PDF_HEADER);
        for (PdfObject obj : sorted) {
          offsets.put(obj.id(), out.size());
          out.write(latin1(obj.id() + " 0 obj\n"));
          for (byte[] chunk : obj.chunks()) {
            out.write(chunk);
          }
          out.write(latin1("\nendobj\n"));
        }

        int xrefOffset = out.size();
        StringBuilder xref = new StringBuilder();
        xref.append("xref\n0 ").append(maxId + 1).append("\n");
        xref.append("0000000000 65535 f \n");
        for (int id = 1; id <= maxId; id++) {
          int off = offsets.getOrDefault(id, 0);
          xref.append(String.format(Locale.ROOT, "%010d 00000 n \n", off));
        }
        out.write(latin1(xref.toString()));
        out.write(latin1(
            "trailer\n<< /Size " + (maxId + 1) + " /Root " + rootId + " 0 R /Info " + infoId
                + " 0 R >>\nstartxref\n" + xrefOffset + "\n%%EOF\n"
        ));
      } catch (IOException ex) {
        throw new IllegalStateException("Failed to write PDF bytes.", ex);
      }
      return out.toByteArray();
    }
  }
}
