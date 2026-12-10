package dev.pallattu.export.core;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-JDK template renderer that resolves placeholders, conditionals, repeating sections,
 * and dynamic bindings into a validated {@link ExportDocument}.
 */
public final class ExportTemplateRenderer {
  private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("\\{\\{\\s*([^{}]+?)\\s*}}");
  private static final Set<String> FORBIDDEN_SEGMENTS = Set.of("__proto__", "constructor", "prototype", "class");

  public enum MissingPlaceholderPolicy {
    EMPTY,
    KEEP,
    THROW
  }

  @FunctionalInterface
  public interface ValueFormatter {
    String format(Object value, String path);
  }

  public record RenderOptions(MissingPlaceholderPolicy missingPlaceholder, ValueFormatter formatValue) {
    public static RenderOptions defaults() {
      return new RenderOptions(MissingPlaceholderPolicy.EMPTY, null);
    }
  }

  private ExportTemplateRenderer() {}

  public static Object resolvePath(Map<String, ?> scope, String path) {
    if (scope == null || path == null) return null;
    String trimmed = path.trim();
    if (trimmed.isEmpty()) return null;

    String[] segments = trimmed.split("\\.", -1);
    Object current = scope;
    for (String segment : segments) {
      if (segment.isEmpty() || FORBIDDEN_SEGMENTS.contains(segment) || current == null) {
        return null;
      }
      if (current instanceof Map<?, ?> map) {
        if (!map.containsKey(segment)) return null;
        current = map.get(segment);
      } else if (current instanceof List<?> list) {
        int idx = parseNonNegativeIndex(segment);
        if (idx < 0 || idx >= list.size()) return null;
        current = list.get(idx);
      } else if (current.getClass().isArray()) {
        int idx = parseNonNegativeIndex(segment);
        int len = Array.getLength(current);
        if (idx < 0 || idx >= len) return null;
        current = Array.get(current, idx);
      } else {
        return null;
      }
    }
    return current;
  }

  public static String interpolate(String input, Map<String, ?> scope, RenderOptions options) {
    if (input == null) return null;
    RenderOptions opts = options == null ? RenderOptions.defaults() : options;
    MissingPlaceholderPolicy policy = opts.missingPlaceholder() == null
        ? MissingPlaceholderPolicy.EMPTY
        : opts.missingPlaceholder();

    Matcher matcher = PLACEHOLDER_PATTERN.matcher(input);
    StringBuilder sb = new StringBuilder();
    while (matcher.find()) {
      String path = matcher.group(1).trim();
      Object resolved = resolvePath(scope, path);
      String replacement;
      if (resolved == null) {
        replacement = switch (policy) {
          case THROW -> throw new IllegalArgumentException(
              "Missing template placeholder value for \"" + path + "\".");
          case KEEP -> matcher.group(0);
          case EMPTY -> "";
        };
      } else if (opts.formatValue() != null) {
        String formatted = opts.formatValue().format(resolved, path);
        replacement = formatted == null ? "" : formatted;
      } else {
        replacement = String.valueOf(resolved);
      }
      matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
    }
    matcher.appendTail(sb);
    return sb.toString();
  }

  public static ExportDocument render(ExportTemplate.DocumentTemplate template, Map<String, ?> data) {
    return render(template, data, RenderOptions.defaults());
  }

  public static ExportDocument render(
      ExportTemplate.DocumentTemplate template,
      Map<String, ?> data,
      RenderOptions options
  ) {
    if (template == null) {
      throw new IllegalArgumentException("DocumentTemplate must not be null.");
    }
    Map<String, Object> rootScope = new LinkedHashMap<>();
    if (data != null) {
      rootScope.putAll(data);
    }
    RenderOptions opts = options == null ? RenderOptions.defaults() : options;

    List<ExportSection> renderedSections = new ArrayList<>();
    for (ExportTemplate.SectionTemplate sec : template.sections()) {
      if (sec.repeatFor() != null && !sec.repeatFor().isBlank()) {
        List<Object> items = toObjectList(resolvePath(rootScope, sec.repeatFor()));
        if (items == null) continue;
        String itemKey = (sec.itemAs() == null || sec.itemAs().isBlank()) ? "item" : sec.itemAs().trim();
        for (int i = 0; i < items.size(); i++) {
          Map<String, Object> itemScope = new LinkedHashMap<>(rootScope);
          itemScope.put(itemKey, items.get(i));
          itemScope.put("$index", i);
          itemScope.put("$number", i + 1);
          ExportSection rendered = renderSection(sec, itemScope, opts);
          if (rendered != null) renderedSections.add(rendered);
        }
      } else {
        ExportSection rendered = renderSection(sec, rootScope, opts);
        if (rendered != null) renderedSections.add(rendered);
      }
    }

    ExportPageSettings page = null;
    if (template.page() != null) {
      ExportPageSettings p = template.page();
      page = new ExportPageSettings(
          p.pdfSize(),
          p.orientation(),
          p.slideAspect(),
          p.marginsPt(),
          p.repeatTableHeaders(),
          p.showPageNumbers(),
          interpolate(p.headerText(), rootScope, opts),
          interpolate(p.footerText(), rootScope, opts)
      );
    }

    ExportTheme theme = null;
    if (template.theme() != null) {
      ExportTheme t = template.theme();
      theme = new ExportTheme(
          t.mode(),
          interpolate(t.fontFamily(), rootScope, opts),
          t.accentColor(),
          t.backgroundColor(),
          t.textColor(),
          t.mutedTextColor(),
          t.borderColor()
      );
    }

    ExportDocument rendered = new ExportDocument(
        template.version() == null ? ExportDocument.VERSION : template.version(),
        interpolate(template.id(), rootScope, opts),
        interpolate(template.title(), rootScope, opts),
        interpolate(template.subtitle(), rootScope, opts),
        interpolate(template.author(), rootScope, opts),
        interpolate(template.createdAt(), rootScope, opts),
        interpolate(template.locale(), rootScope, opts),
        theme,
        page,
        renderedSections,
        interpolate(template.speakerNotes(), rootScope, opts)
    );
    return ExportDocumentValidator.assertValid(rendered);
  }

  public static ExportDocument renderFromJson(String templateJson, Map<String, ?> data) {
    return renderFromJson(templateJson, data, RenderOptions.defaults());
  }

  public static ExportDocument renderFromJson(
      String templateJson,
      Map<String, ?> data,
      RenderOptions options
  ) {
    ExportTemplate.DocumentTemplate template = ExportDocumentJson.parseTemplate(templateJson);
    return render(template, data, options);
  }

  private static ExportSection renderSection(
      ExportTemplate.SectionTemplate sec,
      Map<String, ?> scope,
      RenderOptions opts
  ) {
    if (!isConditionTruthy(sec.when(), scope)) {
      return null;
    }
    List<ExportBlock> blocks = new ArrayList<>();
    for (ExportTemplate.BlockTemplate bt : sec.blocks()) {
      ExportBlock rendered = renderBlock(bt, scope, opts);
      if (rendered != null) blocks.add(rendered);
    }
    return new ExportSection(
        interpolate(sec.id(), scope, opts),
        interpolate(sec.title(), scope, opts),
        interpolate(sec.subtitle(), scope, opts),
        sec.pageBreakBefore(),
        interpolate(sec.speakerNotes(), scope, opts),
        blocks
    );
  }

  private static ExportBlock renderBlock(
      ExportTemplate.BlockTemplate bt,
      Map<String, ?> scope,
      RenderOptions opts
  ) {
    if (!isConditionTruthy(bt.when(), scope)) {
      return null;
    }
    ExportBlock block = bt.block();
    if (block instanceof ExportBlock.HeadingBlock h) {
      return new ExportBlock.HeadingBlock(h.level(), interpolate(h.text(), scope, opts));
    }
    if (block instanceof ExportBlock.TextBlock t) {
      List<String> items = t.items() == null
          ? null
          : t.items().stream().map(s -> interpolate(s, scope, opts)).toList();
      if (bt.itemsBinding() != null && !bt.itemsBinding().isBlank()) {
        List<Object> bound = toObjectList(resolvePath(scope, bt.itemsBinding()));
        if (bound != null) {
          items = bound.stream().map(v -> v == null ? "" : String.valueOf(v)).toList();
        }
      }
      return new ExportBlock.TextBlock(t.variant(), interpolate(t.text(), scope, opts), items, t.tone());
    }
    if (block instanceof ExportBlock.KpiRowBlock k) {
      List<ExportBlock.KpiItem> items = k.items().stream()
          .map(item -> new ExportBlock.KpiItem(
              interpolate(item.label(), scope, opts),
              interpolate(item.value(), scope, opts),
              interpolate(item.delta(), scope, opts),
              item.tone()))
          .toList();
      if (bt.itemsBinding() != null && !bt.itemsBinding().isBlank()) {
        List<Object> bound = toObjectList(resolvePath(scope, bt.itemsBinding()));
        if (bound != null) {
          items = convertKpiItems(bound);
        }
      }
      return new ExportBlock.KpiRowBlock(items);
    }
    if (block instanceof ExportBlock.TableBlock tbl) {
      List<ExportBlock.TableColumn> cols = tbl.columns().stream()
          .map(c -> new ExportBlock.TableColumn(
              c.key(), interpolate(c.label(), scope, opts), c.align(), c.widthRatio(), c.format()))
          .toList();
      List<Map<String, Object>> rows = tbl.rows().stream()
          .map(r -> renderTableRow(r, scope, opts))
          .toList();
      if (bt.rowsBinding() != null && !bt.rowsBinding().isBlank()) {
        List<Object> boundRows = toObjectList(resolvePath(scope, bt.rowsBinding()));
        if (boundRows != null) {
          rows = convertBoundRows(boundRows);
        }
      }
      Map<String, Object> totalsRow = tbl.totalsRow() == null
          ? null
          : renderTableRow(tbl.totalsRow(), scope, opts);
      if (bt.totalsBinding() != null && !bt.totalsBinding().isBlank()) {
        Object boundTotals = resolvePath(scope, bt.totalsBinding());
        if (boundTotals instanceof Map<?, ?> tm) {
          totalsRow = copyStringObjectMap(tm);
        }
      }
      return new ExportBlock.TableBlock(interpolate(tbl.caption(), scope, opts), cols, rows, totalsRow);
    }
    if (block instanceof ExportBlock.ImageBlock img) {
      String dataUrl = interpolate(img.dataUrl(), scope, opts);
      byte[] bytes = img.bytes();
      String mimeType = img.mimeType();
      Integer widthPx = img.widthPx();
      Integer heightPx = img.heightPx();
      String alt = interpolate(img.alt(), scope, opts);
      String caption = interpolate(img.caption(), scope, opts);

      if (bt.sourceBinding() != null && !bt.sourceBinding().isBlank()) {
        Object bound = resolvePath(scope, bt.sourceBinding());
        if (bound instanceof String s) {
          dataUrl = s;
        } else if (bound instanceof byte[] b) {
          bytes = b;
        } else if (bound instanceof ExportBlock.ImageBlock media) {
          if (media.dataUrl() != null) dataUrl = media.dataUrl();
          if (media.bytes() != null) bytes = media.bytes();
          if (media.mimeType() != null) mimeType = media.mimeType();
          if (media.widthPx() != null) widthPx = media.widthPx();
          if (media.heightPx() != null) heightPx = media.heightPx();
          if (media.alt() != null) alt = media.alt();
          if (media.caption() != null) caption = media.caption();
        } else if (bound instanceof Map<?, ?> media) {
          if (media.get("dataUrl") instanceof String s) dataUrl = s;
          if (media.get("bytes") instanceof byte[] b) bytes = b;
          if (media.get("mimeType") instanceof String s) mimeType = s;
          if (media.get("widthPx") instanceof Number n) widthPx = n.intValue();
          if (media.get("heightPx") instanceof Number n) heightPx = n.intValue();
          if (media.get("alt") instanceof String s) alt = s;
          if (media.get("caption") instanceof String s) caption = s;
        }
      }
      return new ExportBlock.ImageBlock(dataUrl, bytes, mimeType, widthPx, heightPx, img.fit(), alt, caption);
    }
    if (block instanceof ExportBlock.SvgBlock svg) {
      return new ExportBlock.SvgBlock(
          interpolate(svg.markup(), scope, opts),
          svg.pngFallbackDataUrl(),
          svg.widthPx(),
          svg.heightPx(),
          interpolate(svg.alt(), scope, opts),
          interpolate(svg.caption(), scope, opts)
      );
    }
    if (block instanceof ExportBlock.SpeakerNotesBlock notes) {
      return new ExportBlock.SpeakerNotesBlock(interpolate(notes.text(), scope, opts));
    }
    return block;
  }

  private static Map<String, Object> renderTableRow(
      Map<String, Object> row, Map<String, ?> scope, RenderOptions opts) {
    Map<String, Object> out = new LinkedHashMap<>();
    for (Map.Entry<String, Object> entry : row.entrySet()) {
      Object val = entry.getValue();
      out.put(entry.getKey(), val instanceof String s ? interpolate(s, scope, opts) : val);
    }
    return out;
  }

  private static List<Map<String, Object>> convertBoundRows(List<Object> boundRows) {
    List<Map<String, Object>> out = new ArrayList<>();
    for (Object item : boundRows) {
      if (item instanceof Map<?, ?> m) {
        out.add(copyStringObjectMap(m));
      }
    }
    return out;
  }

  private static Map<String, Object> copyStringObjectMap(Map<?, ?> src) {
    Map<String, Object> out = new LinkedHashMap<>();
    for (Map.Entry<?, ?> entry : src.entrySet()) {
      out.put(String.valueOf(entry.getKey()), entry.getValue());
    }
    return out;
  }

  private static List<ExportBlock.KpiItem> convertKpiItems(List<Object> bound) {
    List<ExportBlock.KpiItem> items = new ArrayList<>();
    for (Object obj : bound) {
      if (obj instanceof ExportBlock.KpiItem ki) {
        items.add(ki);
      } else if (obj instanceof Map<?, ?> m && m.containsKey("label") && m.containsKey("value")) {
        Object label = m.get("label");
        Object value = m.get("value");
        Object delta = m.get("delta");
        Object tone = m.get("tone");
        items.add(new ExportBlock.KpiItem(
            label == null ? "" : String.valueOf(label),
            value == null ? "" : String.valueOf(value),
            delta == null ? null : String.valueOf(delta),
            tone == null ? null : String.valueOf(tone)
        ));
      }
    }
    return items;
  }

  private static boolean isConditionTruthy(String whenExpr, Map<String, ?> scope) {
    if (whenExpr == null || whenExpr.isBlank()) return true;
    String trimmed = whenExpr.trim();
    boolean negated = trimmed.startsWith("!");
    String path = negated ? trimmed.substring(1).trim() : trimmed;
    Object value = resolvePath(scope, path);
    boolean baseTruthy = isTruthy(value);
    return negated ? !baseTruthy : baseTruthy;
  }

  private static boolean isTruthy(Object value) {
    if (value == null) return false;
    if (value instanceof Boolean b) return b;
    if (value instanceof Number n) {
      double d = n.doubleValue();
      return !Double.isNaN(d) && d != 0.0d;
    }
    if (value instanceof CharSequence cs) return cs.length() > 0;
    if (value instanceof Collection<?> col) return !col.isEmpty();
    if (value instanceof Map<?, ?> map) return !map.isEmpty();
    if (value.getClass().isArray()) return Array.getLength(value) > 0;
    return true;
  }

  private static List<Object> toObjectList(Object val) {
    if (val instanceof List<?> list) {
      return new ArrayList<>(list);
    }
    if (val != null && val.getClass().isArray()) {
      int len = Array.getLength(val);
      List<Object> out = new ArrayList<>(len);
      for (int i = 0; i < len; i++) {
        out.add(Array.get(val, i));
      }
      return out;
    }
    return null;
  }

  private static int parseNonNegativeIndex(String segment) {
    for (int i = 0; i < segment.length(); i++) {
      if (segment.charAt(i) < '0' || segment.charAt(i) > '9') return -1;
    }
    try {
      return Integer.parseInt(segment);
    } catch (NumberFormatException ex) {
      return -1;
    }
  }
}
