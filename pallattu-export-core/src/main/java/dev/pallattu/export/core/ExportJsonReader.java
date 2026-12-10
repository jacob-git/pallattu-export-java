package dev.pallattu.export.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Package-private JSON object reader for {@link ExportDocumentJson}.
 */
final class ExportJsonReader {
  private static final Set<String> THEME_MODES = Set.of("light", "dark");
  private static final Set<String> PDF_SIZES = Set.of("letter", "a4");
  private static final Set<String> ORIENTATIONS = Set.of("portrait", "landscape");
  private static final Set<String> SLIDE_ASPECTS = Set.of("16:9", "4:3");
  private static final Set<String> TEXT_VARIANTS = Set.of("paragraph", "bullets", "callout");
  private static final Set<String> TEXT_TONES = Set.of("neutral", "info", "warning", "positive", "negative");
  private static final Set<String> KPI_TONES = Set.of("neutral", "positive", "negative");
  private static final Set<String> TABLE_ALIGNS = Set.of("left", "center", "right");
  private static final Set<String> TABLE_FORMATS = Set.of("text", "number", "currency", "percent", "date");
  private static final Set<String> IMAGE_MIMES = Set.of("image/png", "image/jpeg");
  private static final Set<String> IMAGE_FITS = Set.of("contain", "cover", "scaleDown");

  private ExportJsonReader() {}

  static ExportDocument readDocument(Map<?, ?> root, List<ExportValidationIssue> issues) {
    Integer ver = reqInt(root, "version", "version", issues);
    String id = optString(root, "id", "id", issues);
    String title = optString(root, "title", "title", issues);
    if (!root.containsKey("title")) {
      issues.add(new ExportValidationIssue("title", "MISSING_FIELD", "title must be a non-blank string."));
    }
    String subtitle = optString(root, "subtitle", "subtitle", issues);
    String author = optString(root, "author", "author", issues);
    String createdAt = optString(root, "createdAt", "createdAt", issues);
    String locale = optString(root, "locale", "locale", issues);
    ExportTheme theme = readTheme(optMap(root, "theme", "theme", issues), issues);
    ExportPageSettings page = readPageSettings(optMap(root, "page", "page", issues), issues);
    String speakerNotes = optString(root, "speakerNotes", "speakerNotes", issues);

    List<ExportSection> sections = new ArrayList<>();
    Object rawSections = root.get("sections");
    if (!root.containsKey("sections") || rawSections == null) {
      issues.add(new ExportValidationIssue("sections", "MISSING_FIELD", "sections must be provided."));
    } else if (!(rawSections instanceof List<?> secList)) {
      issues.add(new ExportValidationIssue("sections", "INVALID_TYPE", "sections must be an array."));
    } else {
      for (int s = 0; s < secList.size(); s++) {
        String sPath = "sections[" + s + "]";
        if (!(secList.get(s) instanceof Map<?, ?> secMap)) {
          issues.add(new ExportValidationIssue(sPath, "INVALID_TYPE", "Section entry must be an object."));
          continue;
        }
        sections.add(readSection(secMap, sPath, issues));
      }
    }
    return new ExportDocument(
        ver == null ? -1 : ver, id, title, subtitle, author, createdAt, locale, theme, page, sections, speakerNotes);
  }

  static ExportTemplate.DocumentTemplate readDocumentTemplate(Map<?, ?> root, List<ExportValidationIssue> issues) {
    Integer version = ExportDocument.VERSION;
    if (root.containsKey("version") && root.get("version") != null) {
      Integer parsedVersion = optInt(root, "version", "version", issues);
      if (parsedVersion != null && parsedVersion != ExportDocument.VERSION) {
        issues.add(new ExportValidationIssue("version", "UNSUPPORTED_VERSION", "Expected template version 1."));
      }
      version = parsedVersion;
    }

    String id = optString(root, "id", "id", issues);
    String title = reqString(root, "title", "title", issues);
    String subtitle = optString(root, "subtitle", "subtitle", issues);
    String author = optString(root, "author", "author", issues);
    String createdAt = optString(root, "createdAt", "createdAt", issues);
    String locale = optString(root, "locale", "locale", issues);
    ExportTheme theme = readTheme(optMap(root, "theme", "theme", issues), issues);
    ExportPageSettings page = readPageSettings(optMap(root, "page", "page", issues), issues);
    String speakerNotes = optString(root, "speakerNotes", "speakerNotes", issues);

    List<ExportTemplate.SectionTemplate> sections = new ArrayList<>();
    Object rawSections = root.get("sections");
    if (!(rawSections instanceof List<?> secList)) {
      issues.add(new ExportValidationIssue("sections", "MISSING_FIELD", "Template sections must be an array."));
    } else {
      for (int s = 0; s < secList.size(); s++) {
        String sPath = "sections[" + s + "]";
        if (!(secList.get(s) instanceof Map<?, ?> secMap)) {
          issues.add(new ExportValidationIssue(sPath, "INVALID_TYPE", "Section entry must be an object."));
          continue;
        }
        sections.add(readSectionTemplate(secMap, sPath, issues));
      }
    }
    return new ExportTemplate.DocumentTemplate(
        version, id, title, subtitle, author, createdAt, locale, theme, page, sections, speakerNotes);
  }

  private static ExportSection readSection(Map<?, ?> secMap, String sPath, List<ExportValidationIssue> issues) {
    String id = optString(secMap, "id", sPath + ".id", issues);
    String title = optString(secMap, "title", sPath + ".title", issues);
    String subtitle = optString(secMap, "subtitle", sPath + ".subtitle", issues);
    Boolean pageBreakBefore = optBool(secMap, "pageBreakBefore", sPath + ".pageBreakBefore", issues);
    String speakerNotes = optString(secMap, "speakerNotes", sPath + ".speakerNotes", issues);
    List<ExportBlock> blocks = new ArrayList<>();
    Object rawBlocks = secMap.get("blocks");
    if (!secMap.containsKey("blocks") || rawBlocks == null) {
      issues.add(new ExportValidationIssue(sPath + ".blocks", "MISSING_FIELD", "Section blocks must be an array."));
    } else if (!(rawBlocks instanceof List<?> bList)) {
      issues.add(new ExportValidationIssue(sPath + ".blocks", "INVALID_TYPE", "blocks must be an array."));
    } else {
      for (int b = 0; b < bList.size(); b++) {
        String bPath = sPath + ".blocks[" + b + "]";
        if (!(bList.get(b) instanceof Map<?, ?> bMap)) {
          issues.add(new ExportValidationIssue(bPath, "INVALID_TYPE", "Block must be an object."));
          continue;
        }
        ExportBlock block = readBlock(bMap, bPath, false, issues);
        if (block != null) blocks.add(block);
      }
    }
    return new ExportSection(id, title, subtitle, pageBreakBefore, speakerNotes, blocks);
  }

  private static ExportTemplate.SectionTemplate readSectionTemplate(
      Map<?, ?> secMap, String sPath, List<ExportValidationIssue> issues) {
    String id = optString(secMap, "id", sPath + ".id", issues);
    String title = optString(secMap, "title", sPath + ".title", issues);
    String subtitle = optString(secMap, "subtitle", sPath + ".subtitle", issues);
    Boolean pageBreakBefore = optBool(secMap, "pageBreakBefore", sPath + ".pageBreakBefore", issues);
    String speakerNotes = optString(secMap, "speakerNotes", sPath + ".speakerNotes", issues);
    String when = optString(secMap, "when", sPath + ".when", issues);
    String repeatFor = optString(secMap, "repeatFor", sPath + ".repeatFor", issues);
    String itemAs = optString(secMap, "itemAs", sPath + ".itemAs", issues);

    List<ExportTemplate.BlockTemplate> blocks = new ArrayList<>();
    Object rawBlocks = secMap.get("blocks");
    if (!(rawBlocks instanceof List<?> bList)) {
      issues.add(new ExportValidationIssue(
          sPath + ".blocks", "MISSING_FIELD", "Template section blocks must be an array."));
    } else {
      for (int b = 0; b < bList.size(); b++) {
        String bPath = sPath + ".blocks[" + b + "]";
        if (!(bList.get(b) instanceof Map<?, ?> bMap)) {
          issues.add(new ExportValidationIssue(bPath, "INVALID_TYPE", "Block must be an object."));
          continue;
        }
        ExportBlock blk = readBlock(bMap, bPath, true, issues);
        if (blk != null) {
          blocks.add(new ExportTemplate.BlockTemplate(
              blk,
              optString(bMap, "when", bPath + ".when", issues),
              optString(bMap, "rowsBinding", bPath + ".rowsBinding", issues),
              optString(bMap, "totalsBinding", bPath + ".totalsBinding", issues),
              optString(bMap, "itemsBinding", bPath + ".itemsBinding", issues),
              optString(bMap, "sourceBinding", bPath + ".sourceBinding", issues)));
        }
      }
    }
    return new ExportTemplate.SectionTemplate(
        id, title, subtitle, pageBreakBefore, speakerNotes, when, repeatFor, itemAs, blocks);
  }

  private static ExportBlock readBlock(
      Map<?, ?> m, String path, boolean templateMode, List<ExportValidationIssue> issues) {
    String type = reqString(m, "type", path + ".type", issues);
    if (type == null) return null;

    return switch (type) {
      case "heading" -> {
        Integer level = reqInt(m, "level", path + ".level", issues);
        String text = optString(m, "text", path + ".text", issues);
        if (text == null && !m.containsKey("text")) {
          issues.add(new ExportValidationIssue(path + ".text", "MISSING_FIELD", "heading requires text."));
        }
        yield new ExportBlock.HeadingBlock(level == null ? 0 : level, text == null ? "" : text);
      }
      case "text" -> {
        String variant = optEnum(m, "variant", path + ".variant", TEXT_VARIANTS, issues);
        String text = optString(m, "text", path + ".text", issues);
        List<String> items = optStringList(m, "items", path + ".items", issues);
        String tone = optEnum(m, "tone", path + ".tone", TEXT_TONES, issues);
        yield new ExportBlock.TextBlock(variant, text, items, tone);
      }
      case "kpiRow" -> {
        List<ExportBlock.KpiItem> items = new ArrayList<>();
        Object rawItems = m.get("items");
        if (rawItems instanceof List<?> list) {
          for (int i = 0; i < list.size(); i++) {
            String iPath = path + ".items[" + i + "]";
            if (!(list.get(i) instanceof Map<?, ?> im)) {
              issues.add(new ExportValidationIssue(iPath, "INVALID_TYPE", "KPI item must be an object."));
              continue;
            }
            String label = reqString(im, "label", iPath + ".label", issues);
            String value = reqString(im, "value", iPath + ".value", issues);
            String delta = optString(im, "delta", iPath + ".delta", issues);
            String tone = optEnum(im, "tone", iPath + ".tone", KPI_TONES, issues);
            items.add(new ExportBlock.KpiItem(label == null ? "" : label, value == null ? "" : value, delta, tone));
          }
        } else if (rawItems != null || !templateMode) {
          issues.add(new ExportValidationIssue(path + ".items", "MISSING_FIELD", "kpiRow requires an items array."));
        }
        yield new ExportBlock.KpiRowBlock(items);
      }
      case "table" -> {
        String caption = optString(m, "caption", path + ".caption", issues);
        List<ExportBlock.TableColumn> cols = new ArrayList<>();
        if (m.get("columns") instanceof List<?> colList) {
          for (int c = 0; c < colList.size(); c++) {
            String cPath = path + ".columns[" + c + "]";
            if (!(colList.get(c) instanceof Map<?, ?> cm)) {
              issues.add(new ExportValidationIssue(cPath, "INVALID_TYPE", "Column must be an object."));
              continue;
            }
            String key = optString(cm, "key", cPath + ".key", issues);
            String label = reqString(cm, "label", cPath + ".label", issues);
            String align = optEnum(cm, "align", cPath + ".align", TABLE_ALIGNS, issues);
            Double widthRatio = optPositiveDouble(cm, "widthRatio", cPath + ".widthRatio", issues);
            String format = optEnum(cm, "format", cPath + ".format", TABLE_FORMATS, issues);
            cols.add(new ExportBlock.TableColumn(key, label == null ? "" : label, align, widthRatio, format));
          }
        } else {
          issues.add(new ExportValidationIssue(path + ".columns", "MISSING_FIELD", "table requires columns array."));
        }
        List<Map<String, Object>> rows = readTableRows(m.get("rows"), path + ".rows", templateMode, issues);
        Map<String, Object> totals = readTableRowMap(m.get("totalsRow"), path + ".totalsRow", issues);
        yield new ExportBlock.TableBlock(caption, cols, rows, totals);
      }
      case "image" -> {
        String dataUrl = optString(m, "dataUrl", path + ".dataUrl", issues);
        String mimeType = optEnum(m, "mimeType", path + ".mimeType", IMAGE_MIMES, issues);
        Integer widthPx = optPositiveInt(m, "widthPx", path + ".widthPx", issues);
        Integer heightPx = optPositiveInt(m, "heightPx", path + ".heightPx", issues);
        String fit = optEnum(m, "fit", path + ".fit", IMAGE_FITS, issues);
        String alt = optString(m, "alt", path + ".alt", issues);
        if (alt == null && !templateMode && !m.containsKey("alt")) {
          issues.add(new ExportValidationIssue(path + ".alt", "MISSING_FIELD", "image block requires alt."));
        }
        String caption = optString(m, "caption", path + ".caption", issues);
        yield new ExportBlock.ImageBlock(
            dataUrl, null, mimeType, widthPx, heightPx, fit, alt == null ? "" : alt, caption);
      }
      case "svg" -> {
        String markup = optString(m, "markup", path + ".markup", issues);
        String fallback = optString(m, "pngFallbackDataUrl", path + ".pngFallbackDataUrl", issues);
        Integer widthPx = optPositiveInt(m, "widthPx", path + ".widthPx", issues);
        Integer heightPx = optPositiveInt(m, "heightPx", path + ".heightPx", issues);
        String alt = optString(m, "alt", path + ".alt", issues);
        String caption = optString(m, "caption", path + ".caption", issues);
        yield new ExportBlock.SvgBlock(
            markup == null ? "" : markup, fallback, widthPx, heightPx, alt == null ? "" : alt, caption);
      }
      case "pageBreak" -> new ExportBlock.PageBreakBlock();
      case "slideBreak" -> new ExportBlock.SlideBreakBlock();
      case "speakerNotes" -> {
        String text = optString(m, "text", path + ".text", issues);
        if (!m.containsKey("text")) {
          issues.add(new ExportValidationIssue(path + ".text", "MISSING_FIELD", "speakerNotes requires text."));
        }
        yield new ExportBlock.SpeakerNotesBlock(text == null ? "" : text);
      }
      default -> {
        issues.add(new ExportValidationIssue(path + ".type", "UNKNOWN_BLOCK_TYPE", "Unknown block type: " + type));
        yield null;
      }
    };
  }

  private static ExportTheme readTheme(Map<?, ?> m, List<ExportValidationIssue> issues) {
    if (m == null) return null;
    return new ExportTheme(
        optEnum(m, "mode", "theme.mode", THEME_MODES, issues),
        optString(m, "fontFamily", "theme.fontFamily", issues),
        optString(m, "accentColor", "theme.accentColor", issues),
        optString(m, "backgroundColor", "theme.backgroundColor", issues),
        optString(m, "textColor", "theme.textColor", issues),
        optString(m, "mutedTextColor", "theme.mutedTextColor", issues),
        optString(m, "borderColor", "theme.borderColor", issues));
  }

  private static ExportPageSettings readPageSettings(Map<?, ?> m, List<ExportValidationIssue> issues) {
    if (m == null) return null;
    ExportMargins margins = null;
    Map<?, ?> mgMap = optMap(m, "marginsPt", "page.marginsPt", issues);
    if (mgMap != null) {
      Double top = reqNonNegativeDouble(mgMap, "top", "page.marginsPt.top", issues);
      Double right = reqNonNegativeDouble(mgMap, "right", "page.marginsPt.right", issues);
      Double bottom = reqNonNegativeDouble(mgMap, "bottom", "page.marginsPt.bottom", issues);
      Double left = reqNonNegativeDouble(mgMap, "left", "page.marginsPt.left", issues);
      if (top != null && right != null && bottom != null && left != null) {
        margins = new ExportMargins(top, right, bottom, left);
      }
    }
    return new ExportPageSettings(
        optEnum(m, "pdfSize", "page.pdfSize", PDF_SIZES, issues),
        optEnum(m, "orientation", "page.orientation", ORIENTATIONS, issues),
        optEnum(m, "slideAspect", "page.slideAspect", SLIDE_ASPECTS, issues),
        margins,
        optBool(m, "repeatTableHeaders", "page.repeatTableHeaders", issues),
        optBool(m, "showPageNumbers", "page.showPageNumbers", issues),
        optString(m, "headerText", "page.headerText", issues),
        optString(m, "footerText", "page.footerText", issues));
  }

  private static List<Map<String, Object>> readTableRows(
      Object raw, String path, boolean templateMode, List<ExportValidationIssue> issues) {
    if (raw == null) {
      if (!templateMode) {
        issues.add(new ExportValidationIssue(path, "MISSING_FIELD", "table requires a rows array."));
      }
      return List.of();
    }
    if (!(raw instanceof List<?> list)) {
      issues.add(new ExportValidationIssue(path, "INVALID_TYPE", "rows must be an array."));
      return List.of();
    }
    List<Map<String, Object>> rows = new ArrayList<>();
    for (int i = 0; i < list.size(); i++) {
      Map<String, Object> row = readTableRowMap(list.get(i), path + "[" + i + "]", issues);
      if (row != null) rows.add(row);
    }
    return rows;
  }

  private static Map<String, Object> readTableRowMap(Object raw, String path, List<ExportValidationIssue> issues) {
    if (raw == null) return null;
    if (!(raw instanceof Map<?, ?> src)) {
      issues.add(new ExportValidationIssue(path, "INVALID_TYPE", "Row must be an object."));
      return null;
    }
    Map<String, Object> out = new LinkedHashMap<>();
    for (Map.Entry<?, ?> entry : src.entrySet()) {
      String key = String.valueOf(entry.getKey());
      Object val = entry.getValue();
      if (val != null && !(val instanceof String) && !(val instanceof Number) && !(val instanceof Boolean)) {
        issues.add(new ExportValidationIssue(
            path + "." + key, "INVALID_TYPE", "Cell value must be string, number, boolean, or null."));
      } else {
        out.put(key, val);
      }
    }
    return out;
  }

  private static String optString(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    Object v = m.get(key);
    if (v == null) return null;
    if (v instanceof String s) return s;
    issues.add(new ExportValidationIssue(path, "INVALID_TYPE", key + " must be a string."));
    return null;
  }

  private static String reqString(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    if (!m.containsKey(key) || m.get(key) == null) {
      issues.add(new ExportValidationIssue(path, "MISSING_FIELD", key + " is required."));
      return null;
    }
    return optString(m, key, path, issues);
  }

  private static String optEnum(
      Map<?, ?> m, String key, String path, Set<String> allowed, List<ExportValidationIssue> issues) {
    String val = optString(m, key, path, issues);
    if (val != null && !allowed.contains(val)) {
      issues.add(new ExportValidationIssue(path, "INVALID_VALUE", "Invalid " + key + ": " + val));
    }
    return val;
  }

  private static Boolean optBool(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    Object v = m.get(key);
    if (v == null) return null;
    if (v instanceof Boolean b) return b;
    issues.add(new ExportValidationIssue(path, "INVALID_TYPE", key + " must be a boolean."));
    return null;
  }

  private static Integer optInt(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    Object v = m.get(key);
    if (v == null) return null;
    if (v instanceof Long l && l >= Integer.MIN_VALUE && l <= Integer.MAX_VALUE) return l.intValue();
    if (v instanceof Integer i) return i;
    issues.add(new ExportValidationIssue(path, "INVALID_VALUE", key + " must be an integer."));
    return null;
  }

  private static Integer reqInt(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    if (!m.containsKey(key) || m.get(key) == null) {
      issues.add(new ExportValidationIssue(path, "MISSING_FIELD", key + " is required."));
      return null;
    }
    return optInt(m, key, path, issues);
  }

  private static Integer optPositiveInt(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    Integer val = optInt(m, key, path, issues);
    if (val != null && val <= 0) {
      issues.add(new ExportValidationIssue(path, "INVALID_VALUE", key + " must be greater than 0."));
    }
    return val;
  }

  private static Double optPositiveDouble(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    Object v = m.get(key);
    if (v == null) return null;
    if (!(v instanceof Number n)) {
      issues.add(new ExportValidationIssue(path, "INVALID_TYPE", key + " must be a number."));
      return null;
    }
    double d = n.doubleValue();
    if (!Double.isFinite(d) || d <= 0) {
      issues.add(new ExportValidationIssue(path, "INVALID_VALUE", key + " must be greater than 0."));
    }
    return d;
  }

  private static Double reqNonNegativeDouble(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    if (!m.containsKey(key) || m.get(key) == null) {
      issues.add(new ExportValidationIssue(path, "MISSING_FIELD", key + " is required."));
      return null;
    }
    Object v = m.get(key);
    if (!(v instanceof Number n)) {
      issues.add(new ExportValidationIssue(path, "INVALID_TYPE", key + " must be a number."));
      return null;
    }
    double d = n.doubleValue();
    if (!Double.isFinite(d) || d < 0) {
      issues.add(new ExportValidationIssue(path, "INVALID_VALUE", key + " must be >= 0."));
    }
    return d;
  }

  private static Map<?, ?> optMap(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    Object v = m.get(key);
    if (v == null) return null;
    if (v instanceof Map<?, ?> sub) return sub;
    issues.add(new ExportValidationIssue(path, "INVALID_TYPE", key + " must be an object."));
    return null;
  }

  private static List<String> optStringList(Map<?, ?> m, String key, String path, List<ExportValidationIssue> issues) {
    Object v = m.get(key);
    if (v == null) return null;
    if (!(v instanceof List<?> list)) {
      issues.add(new ExportValidationIssue(path, "INVALID_TYPE", key + " must be an array of strings."));
      return null;
    }
    List<String> out = new ArrayList<>(list.size());
    for (int i = 0; i < list.size(); i++) {
      if (list.get(i) instanceof String s) {
        out.add(s);
      } else {
        issues.add(new ExportValidationIssue(path + "[" + i + "]", "INVALID_TYPE", "List item must be a string."));
      }
    }
    return out;
  }
}
