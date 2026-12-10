package dev.pallattu.export.pptx;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class PptxZipSupport {
  public static final int DEFAULT_MAX_ENTRIES = 2000;
  public static final long DEFAULT_MAX_UNCOMPRESSED_BYTES = 100L * 1024L * 1024L;

  private PptxZipSupport() {}

  public static byte[] writeZip(Map<String, byte[]> entries) {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    try (ZipOutputStream zos = new ZipOutputStream(baos, StandardCharsets.UTF_8)) {
      for (var entry : entries.entrySet()) {
        ZipEntry ze = new ZipEntry(entry.getKey());
        zos.putNextEntry(ze);
        zos.write(entry.getValue());
        zos.closeEntry();
      }
    } catch (IOException ex) {
      throw new IllegalStateException("Failed to build PPTX ZIP archive.", ex);
    }
    return baos.toByteArray();
  }

  public static Map<String, byte[]> readZip(byte[] zipBytes) {
    return readZip(zipBytes, DEFAULT_MAX_ENTRIES, DEFAULT_MAX_UNCOMPRESSED_BYTES);
  }

  public static Map<String, byte[]> readZip(byte[] zipBytes, int maxEntries, long maxTotalUncompressedBytes) {
    if (zipBytes == null || zipBytes.length < 22) {
      throw new IllegalArgumentException("Input is not a valid ZIP archive.");
    }
    Map<String, byte[]> out = new LinkedHashMap<>();
    byte[] buffer = new byte[8192];
    long totalBytes = 0;

    try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes), StandardCharsets.UTF_8)) {
      ZipEntry ze;
      while ((ze = zis.getNextEntry()) != null) {
        if (out.size() >= maxEntries) {
          throw new IllegalArgumentException("ZIP entry count exceeds maxEntries (" + maxEntries + ").");
        }
        String rawName = ze.getName();
        if (ze.isDirectory() || rawName.endsWith("/")) {
          zis.closeEntry();
          continue;
        }
        String safeName = normalizeSafeEntryName(rawName);
        ByteArrayOutputStream entryOut = new ByteArrayOutputStream();
        int n;
        while ((n = zis.read(buffer)) > 0) {
          totalBytes += n;
          if (totalBytes > maxTotalUncompressedBytes) {
            throw new IllegalArgumentException("ZIP uncompressed size exceeds allowed budget.");
          }
          entryOut.write(buffer, 0, n);
        }
        out.put(safeName, entryOut.toByteArray());
        zis.closeEntry();
      }
    } catch (IOException ex) {
      throw new IllegalArgumentException("Failed to read PPTX ZIP archive: " + ex.getMessage(), ex);
    }
    return out;
  }

  private static String normalizeSafeEntryName(String rawName) {
    String normalized = rawName.replace('\\', '/').replaceFirst("^/+", "");
    for (String seg : normalized.split("/")) {
      if ("..".equals(seg)) {
        throw new IllegalArgumentException("Unsafe ZIP entry path traversal: " + rawName);
      }
    }
    if (normalized.isEmpty()) {
      throw new IllegalArgumentException("ZIP entry name must not be empty.");
    }
    return normalized;
  }
}
