package dev.pallattu.export.core;

import java.util.Objects;

public record ExportArtifact(
    String format,
    String mimeType,
    String fileName,
    byte[] bytes,
    int pageCount
) {
  public ExportArtifact {
    Objects.requireNonNull(format, "format must not be null");
    Objects.requireNonNull(mimeType, "mimeType must not be null");
    Objects.requireNonNull(fileName, "fileName must not be null");
    bytes = Objects.requireNonNull(bytes, "bytes must not be null").clone();
  }

  @Override
  public byte[] bytes() {
    return bytes.clone();
  }
}
