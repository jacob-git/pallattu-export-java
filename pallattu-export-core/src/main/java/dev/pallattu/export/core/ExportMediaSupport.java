package dev.pallattu.export.core;

import java.util.Base64;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ExportMediaSupport {
  private static final Pattern DATA_URL_RE = Pattern.compile(
      "^data:image/(png|jpeg|jpg);base64,([A-Za-z0-9+/=\\r\\n]+)$",
      Pattern.CASE_INSENSITIVE
  );

  public record ParsedDataUrl(String mimeType, byte[] bytes) {}

  public record ImageDimensions(int width, int height) {}

  private ExportMediaSupport() {}

  public static ParsedDataUrl parseImageDataUrl(String dataUrl) {
    if (dataUrl == null || dataUrl.isBlank()) return null;
    Matcher m = DATA_URL_RE.matcher(dataUrl.trim());
    if (!m.matches()) return null;
    String rawKind = m.group(1).toLowerCase(Locale.ROOT);
    String mimeType = "png".equals(rawKind) ? "image/png" : "image/jpeg";
    String base64Body = m.group(2).replaceAll("\\s+", "");
    try {
      byte[] bytes = Base64.getDecoder().decode(base64Body);
      return new ParsedDataUrl(mimeType, bytes);
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  public static ImageDimensions readImageDimensions(byte[] bytes, String mimeType) {
    if (bytes == null || bytes.length < 24) {
      if ("image/jpeg".equals(mimeType) && bytes != null) {
        return readJpegDimensions(bytes);
      }
      return null;
    }
    if ("image/png".equals(mimeType) || isPngHeader(bytes)) {
      if (bytes.length < 24 || bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R') {
        return null;
      }
      int w = readUint32BE(bytes, 16);
      int h = readUint32BE(bytes, 20);
      return w > 0 && h > 0 ? new ImageDimensions(w, h) : null;
    }
    return readJpegDimensions(bytes);
  }

  private static boolean isPngHeader(byte[] b) {
    return b.length >= 8
        && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
        && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A;
  }

  private static ImageDimensions readJpegDimensions(byte[] bytes) {
    if (bytes.length < 4 || (bytes[0] & 0xFF) != 0xFF || (bytes[1] & 0xFF) != 0xD8) {
      return null;
    }
    int pos = 2;
    while (pos + 4 < bytes.length) {
      if ((bytes[pos] & 0xFF) != 0xFF) {
        pos++;
        continue;
      }
      while (pos < bytes.length && (bytes[pos] & 0xFF) == 0xFF) {
        pos++;
      }
      if (pos >= bytes.length) break;
      int marker = bytes[pos++] & 0xFF;
      if (marker == 0xD9 || marker == 0xDA) break;
      if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) continue;
      if (pos + 2 > bytes.length) break;
      int segLen = readUint16BE(bytes, pos);
      if (segLen < 2 || pos + segLen > bytes.length) break;

      boolean isSof = (marker >= 0xC0 && marker <= 0xC3)
          || (marker >= 0xC5 && marker <= 0xC7)
          || (marker >= 0xC9 && marker <= 0xCB)
          || (marker >= 0xCD && marker <= 0xCF);
      if (isSof && segLen >= 7 && pos + 7 < bytes.length) {
        int h = readUint16BE(bytes, pos + 3);
        int w = readUint16BE(bytes, pos + 5);
        return w > 0 && h > 0 ? new ImageDimensions(w, h) : null;
      }
      pos += segLen;
    }
    return null;
  }

  private static int readUint16BE(byte[] b, int off) {
    return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
  }

  private static int readUint32BE(byte[] b, int off) {
    return ((b[off] & 0xFF) << 24)
        | ((b[off + 1] & 0xFF) << 16)
        | ((b[off + 2] & 0xFF) << 8)
        | (b[off + 3] & 0xFF);
  }
}
