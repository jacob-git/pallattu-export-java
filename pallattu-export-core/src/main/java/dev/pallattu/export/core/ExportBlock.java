package dev.pallattu.export.core;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public sealed interface ExportBlock permits
    ExportBlock.HeadingBlock,
    ExportBlock.TextBlock,
    ExportBlock.KpiRowBlock,
    ExportBlock.TableBlock,
    ExportBlock.ImageBlock,
    ExportBlock.SvgBlock,
    ExportBlock.PageBreakBlock,
    ExportBlock.SlideBreakBlock,
    ExportBlock.SpeakerNotesBlock {

  record HeadingBlock(int level, String text) implements ExportBlock {}

  record TextBlock(String variant, String text, List<String> items, String tone) implements ExportBlock {
    public TextBlock {
      items = items == null ? null : List.copyOf(items);
    }

    public static TextBlock paragraph(String text) {
      return new TextBlock("paragraph", text, null, null);
    }

    public static TextBlock bullets(List<String> items) {
      return new TextBlock("bullets", null, items, null);
    }

    public static TextBlock callout(String text, String tone) {
      return new TextBlock("callout", text, null, tone);
    }
  }

  record KpiItem(String label, String value, String delta, String tone) {}

  record KpiRowBlock(List<KpiItem> items) implements ExportBlock {
    public KpiRowBlock {
      items = items == null ? List.of() : List.copyOf(items);
    }
  }

  record TableColumn(String key, String label, String align, Double widthRatio, String format) {
    public static TableColumn of(String key, String label, String align, String format) {
      return new TableColumn(key, label, align, null, format);
    }
  }

  record TableBlock(
      String caption,
      List<TableColumn> columns,
      List<Map<String, Object>> rows,
      Map<String, Object> totalsRow
  ) implements ExportBlock {
    public TableBlock {
      columns = columns == null ? List.of() : List.copyOf(columns);
      rows = rows == null
          ? List.of()
          : rows.stream()
              .map(r -> Collections.unmodifiableMap(new LinkedHashMap<>(r)))
              .toList();
      totalsRow = totalsRow == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(totalsRow));
    }
  }

  record ImageBlock(
      String dataUrl,
      byte[] bytes,
      String mimeType,
      Integer widthPx,
      Integer heightPx,
      String fit,
      String alt,
      String caption
  ) implements ExportBlock {
    public ImageBlock {
      bytes = bytes == null ? null : bytes.clone();
    }

    @Override
    public byte[] bytes() {
      return bytes == null ? null : bytes.clone();
    }
  }

  record SvgBlock(
      String markup,
      String pngFallbackDataUrl,
      Integer widthPx,
      Integer heightPx,
      String alt,
      String caption
  ) implements ExportBlock {}

  record PageBreakBlock() implements ExportBlock {}

  record SlideBreakBlock() implements ExportBlock {}

  record SpeakerNotesBlock(String text) implements ExportBlock {}
}
