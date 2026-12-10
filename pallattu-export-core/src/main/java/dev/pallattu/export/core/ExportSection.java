package dev.pallattu.export.core;

import java.util.List;

public record ExportSection(
    String id,
    String title,
    String subtitle,
    Boolean pageBreakBefore,
    String speakerNotes,
    List<ExportBlock> blocks
) {
  public ExportSection {
    blocks = blocks == null ? List.of() : List.copyOf(blocks);
  }

  public static ExportSection of(String title, List<ExportBlock> blocks) {
    return new ExportSection(null, title, null, null, null, blocks);
  }
}
