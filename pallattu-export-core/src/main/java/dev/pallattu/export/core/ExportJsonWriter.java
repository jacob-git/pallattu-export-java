package dev.pallattu.export.core;

import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Package-private JSON object builder for {@link ExportDocumentJson}.
 */
final class ExportJsonWriter {
  private ExportJsonWriter() {}

  static Map<String, Object> toJsonMap(ExportDocument doc, ExportDocumentJson.SerializeOptions opts) {
    Map<String, Object> map = new LinkedHashMap<>();
    map.put("version", doc.version());
    putIfNotNull(map, "id", doc.id());
    map.put("title", doc.title());
    putIfNotNull(map, "subtitle", doc.subtitle());
    putIfNotNull(map, "author", doc.author());
    putIfNotNull(map, "createdAt", doc.createdAt());
    putIfNotNull(map, "locale", doc.locale());
    if (doc.theme() != null) map.put("theme", themeToMap(doc.theme()));
    if (doc.page() != null) map.put("page", pageToMap(doc.page()));

    List<Object> secs = new ArrayList<>();
    for (int s = 0; s < doc.sections().size(); s++) {
      secs.add(sectionToMap(doc.sections().get(s), s, opts));
    }
    map.put("sections", secs);
    putIfNotNull(map, "speakerNotes", doc.speakerNotes());
    return map;
  }

  private static Map<String, Object> themeToMap(ExportTheme t) {
    Map<String, Object> m = new LinkedHashMap<>();
    putIfNotNull(m, "mode", t.mode());
    putIfNotNull(m, "fontFamily", t.fontFamily());
    putIfNotNull(m, "accentColor", t.accentColor());
    putIfNotNull(m, "backgroundColor", t.backgroundColor());
    putIfNotNull(m, "textColor", t.textColor());
    putIfNotNull(m, "mutedTextColor", t.mutedTextColor());
    putIfNotNull(m, "borderColor", t.borderColor());
    return m;
  }

  private static Map<String, Object> pageToMap(ExportPageSettings p) {
    Map<String, Object> m = new LinkedHashMap<>();
    putIfNotNull(m, "pdfSize", p.pdfSize());
    putIfNotNull(m, "orientation", p.orientation());
    putIfNotNull(m, "slideAspect", p.slideAspect());
    if (p.marginsPt() != null) {
      Map<String, Object> mg = new LinkedHashMap<>();
      mg.put("top", p.marginsPt().top());
      mg.put("right", p.marginsPt().right());
      mg.put("bottom", p.marginsPt().bottom());
      mg.put("left", p.marginsPt().left());
      m.put("marginsPt", mg);
    }
    putIfNotNull(m, "repeatTableHeaders", p.repeatTableHeaders());
    putIfNotNull(m, "showPageNumbers", p.showPageNumbers());
    putIfNotNull(m, "headerText", p.headerText());
    putIfNotNull(m, "footerText", p.footerText());
    return m;
  }

  private static Map<String, Object> sectionToMap(
      ExportSection sec, int sIdx, ExportDocumentJson.SerializeOptions opts) {
    Map<String, Object> m = new LinkedHashMap<>();
    putIfNotNull(m, "id", sec.id());
    putIfNotNull(m, "title", sec.title());
    putIfNotNull(m, "subtitle", sec.subtitle());
    putIfNotNull(m, "pageBreakBefore", sec.pageBreakBefore());
    putIfNotNull(m, "speakerNotes", sec.speakerNotes());
    List<Object> blocks = new ArrayList<>();
    for (int b = 0; b < sec.blocks().size(); b++) {
      blocks.add(blockToMap(sec.blocks().get(b), "sections[" + sIdx + "].blocks[" + b + "]", opts));
    }
    m.put("blocks", blocks);
    return m;
  }

  private static Map<String, Object> blockToMap(
      ExportBlock block, String path, ExportDocumentJson.SerializeOptions opts) {
    Map<String, Object> m = new LinkedHashMap<>();
    if (block instanceof ExportBlock.HeadingBlock h) {
      m.put("type", "heading");
      m.put("level", h.level());
      m.put("text", h.text());
    } else if (block instanceof ExportBlock.TextBlock t) {
      m.put("type", "text");
      putIfNotNull(m, "variant", t.variant());
      putIfNotNull(m, "text", t.text());
      putIfNotNull(m, "items", t.items());
      putIfNotNull(m, "tone", t.tone());
    } else if (block instanceof ExportBlock.KpiRowBlock k) {
      m.put("type", "kpiRow");
      List<Object> items = new ArrayList<>();
      for (ExportBlock.KpiItem item : k.items()) {
        Map<String, Object> im = new LinkedHashMap<>();
        im.put("label", item.label());
        im.put("value", item.value());
        putIfNotNull(im, "delta", item.delta());
        putIfNotNull(im, "tone", item.tone());
        items.add(im);
      }
      m.put("items", items);
    } else if (block instanceof ExportBlock.TableBlock tbl) {
      m.put("type", "table");
      putIfNotNull(m, "caption", tbl.caption());
      List<Object> cols = new ArrayList<>();
      for (ExportBlock.TableColumn c : tbl.columns()) {
        Map<String, Object> cm = new LinkedHashMap<>();
        cm.put("key", c.key());
        cm.put("label", c.label());
        putIfNotNull(cm, "align", c.align());
        putIfNotNull(cm, "widthRatio", c.widthRatio());
        putIfNotNull(cm, "format", c.format());
        cols.add(cm);
      }
      m.put("columns", cols);
      m.put("rows", tbl.rows());
      putIfNotNull(m, "totalsRow", tbl.totalsRow());
    } else if (block instanceof ExportBlock.ImageBlock img) {
      m.put("type", "image");
      String dataUrl = img.dataUrl();
      String mimeType = img.mimeType();
      byte[] rawBytes = img.bytes();
      if (rawBytes != null && dataUrl == null) {
        if (!opts.encodeBinaryMedia()) {
          throw new ExportValidationException(List.of(new ExportValidationIssue(
              path + ".bytes", "BINARY_MEDIA_NOT_SERIALIZABLE",
              "Image bytes must be encoded as dataUrl for JSON serialization.")));
        }
        mimeType = mimeType != null ? mimeType : "image/png";
        dataUrl = "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(rawBytes);
      }
      putIfNotNull(m, "dataUrl", dataUrl);
      putIfNotNull(m, "mimeType", mimeType);
      putIfNotNull(m, "widthPx", img.widthPx());
      putIfNotNull(m, "heightPx", img.heightPx());
      putIfNotNull(m, "fit", img.fit());
      m.put("alt", img.alt());
      putIfNotNull(m, "caption", img.caption());
    } else if (block instanceof ExportBlock.SvgBlock svg) {
      m.put("type", "svg");
      m.put("markup", svg.markup());
      putIfNotNull(m, "pngFallbackDataUrl", svg.pngFallbackDataUrl());
      putIfNotNull(m, "widthPx", svg.widthPx());
      putIfNotNull(m, "heightPx", svg.heightPx());
      m.put("alt", svg.alt());
      putIfNotNull(m, "caption", svg.caption());
    } else if (block instanceof ExportBlock.PageBreakBlock) {
      m.put("type", "pageBreak");
    } else if (block instanceof ExportBlock.SlideBreakBlock) {
      m.put("type", "slideBreak");
    } else if (block instanceof ExportBlock.SpeakerNotesBlock notes) {
      m.put("type", "speakerNotes");
      m.put("text", notes.text());
    }
    return m;
  }

  private static void putIfNotNull(Map<String, Object> map, String key, Object val) {
    if (val != null) map.put(key, val);
  }
}
