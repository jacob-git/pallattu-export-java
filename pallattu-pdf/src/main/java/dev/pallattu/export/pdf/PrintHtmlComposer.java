package dev.pallattu.export.pdf;

import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportDocumentValidator;
import dev.pallattu.export.core.ExportMargins;
import dev.pallattu.export.core.ExportResolvedTheme;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.core.ExportValueFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public final class PrintHtmlComposer {
  private static final Pattern SCRIPT_RE = Pattern.compile("<script[\\s\\S]*?</script>", Pattern.CASE_INSENSITIVE);
  private static final Pattern FOREIGN_OBJ_RE = Pattern.compile("<foreignObject[\\s\\S]*?</foreignObject>", Pattern.CASE_INSENSITIVE);
  private static final Pattern EVENT_ATTR_RE = Pattern.compile("\\son[a-z]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*'|[^\\s>]+)", Pattern.CASE_INSENSITIVE);
  private static final Pattern JS_URI_RE = Pattern.compile("javascript\\s*:", Pattern.CASE_INSENSITIVE);

  private PrintHtmlComposer() {}

  private static String escapeHtml(String text) {
    if (text == null || text.isEmpty()) return "";
    return text.replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;");
  }

  private static String sanitizeSvg(String markup) {
    if (markup == null) return "";
    String out = SCRIPT_RE.matcher(markup).replaceAll("");
    out = FOREIGN_OBJ_RE.matcher(out).replaceAll("");
    out = EVENT_ATTR_RE.matcher(out).replaceAll("");
    return JS_URI_RE.matcher(out).replaceAll("");
  }

  private static String alignClass(String align) {
    if ("center".equals(align)) return "pe-align-center";
    if ("right".equals(align)) return "pe-align-right";
    return "pe-align-left";
  }

  private static String renderBlock(ExportBlock block, String locale, boolean repeatHeaders) {
    if (block instanceof ExportBlock.HeadingBlock h) {
      return "<h" + h.level() + " class=\"pe-heading pe-h" + h.level() + "\">"
          + escapeHtml(h.text()) + "</h" + h.level() + ">";
    }
    if (block instanceof ExportBlock.TextBlock t) {
      String variant = t.variant() != null ? t.variant() : "paragraph";
      if ("bullets".equals(variant)) {
        StringBuilder items = new StringBuilder();
        if (t.items() != null) {
          for (String item : t.items()) {
            items.append("<li>").append(escapeHtml(item)).append("</li>");
          }
        }
        return "<ul class=\"pe-bullets\">" + items + "</ul>";
      }
      if ("callout".equals(variant)) {
        String tone = t.tone() != null ? t.tone() : "info";
        return "<aside class=\"pe-callout pe-tone-" + escapeHtml(tone) + "\"><p>"
            + escapeHtml(t.text()) + "</p></aside>";
      }
      return "<p class=\"pe-paragraph\">" + escapeHtml(t.text()) + "</p>";
    }
    if (block instanceof ExportBlock.KpiRowBlock k) {
      StringBuilder cards = new StringBuilder();
      for (var item : k.items()) {
        String tone = item.tone() != null ? item.tone() : "neutral";
        String delta = item.delta() != null && !item.delta().isEmpty()
            ? "<div class=\"pe-kpi-delta pe-tone-" + escapeHtml(tone) + "\">" + escapeHtml(item.delta()) + "</div>"
            : "";
        cards.append("<div class=\"pe-kpi-card\"><div class=\"pe-kpi-label\">")
            .append(escapeHtml(item.label())).append("</div><div class=\"pe-kpi-value\">")
            .append(escapeHtml(item.value())).append("</div>").append(delta).append("</div>");
      }
      return "<div class=\"pe-kpi-row\">" + cards + "</div>";
    }
    if (block instanceof ExportBlock.TableBlock tbl) {
      String caption = tbl.caption() != null ? "<caption>" + escapeHtml(tbl.caption()) + "</caption>" : "";
      StringBuilder head = new StringBuilder();
      for (var col : tbl.columns()) {
        String wStyle = col.widthRatio() != null
            ? String.format(Locale.ROOT, " style=\"width:%.1f%%\"", col.widthRatio() * 100.0)
            : "";
        head.append("<th scope=\"col\" class=\"").append(alignClass(col.align())).append("\"").append(wStyle)
            .append(">").append(escapeHtml(col.label())).append("</th>");
      }
      StringBuilder body = new StringBuilder();
      for (Map<String, Object> row : tbl.rows()) {
        body.append("<tr>");
        for (var col : tbl.columns()) {
          String cell = ExportValueFormatter.formatTableCellValue(row.get(col.key()), col.format(), locale);
          body.append("<td class=\"").append(alignClass(col.align())).append("\">")
              .append(escapeHtml(cell)).append("</td>");
        }
        body.append("</tr>");
      }
      String totals = "";
      if (tbl.totalsRow() != null) {
        StringBuilder tds = new StringBuilder();
        for (var col : tbl.columns()) {
          String cell = ExportValueFormatter.formatTableCellValue(tbl.totalsRow().get(col.key()), col.format(), locale);
          tds.append("<td class=\"").append(alignClass(col.align())).append("\">")
              .append(escapeHtml(cell)).append("</td>");
        }
        totals = "<tfoot><tr>" + tds + "</tr></tfoot>";
      }
      String theadAttr = repeatHeaders ? " class=\"pe-repeat-head\"" : "";
      return "<div class=\"pe-table-wrap\"><table class=\"pe-table\">" + caption
          + "<thead" + theadAttr + "><tr>" + head + "</tr></thead><tbody>" + body + "</tbody>" + totals + "</table></div>";
    }
    if (block instanceof ExportBlock.ImageBlock img) {
      String src = img.dataUrl() != null ? img.dataUrl() : "";
      String fit = img.fit() != null ? img.fit() : "contain";
      String cap = img.caption() != null ? "<figcaption>" + escapeHtml(img.caption()) + "</figcaption>" : "";
      if (src.isEmpty()) {
        return "<figure class=\"pe-figure pe-figure-placeholder\"><p>" + escapeHtml(img.alt()) + "</p>" + cap + "</figure>";
      }
      return "<figure class=\"pe-figure\"><img src=\"" + escapeHtml(src) + "\" alt=\"" + escapeHtml(img.alt())
          + "\" style=\"object-fit:" + escapeHtml(fit) + "\" />" + cap + "</figure>";
    }
    if (block instanceof ExportBlock.SvgBlock svg) {
      String cap = svg.caption() != null ? "<figcaption>" + escapeHtml(svg.caption()) + "</figcaption>" : "";
      return "<figure class=\"pe-figure pe-svg-figure\" role=\"img\" aria-label=\"" + escapeHtml(svg.alt()) + "\">"
          + sanitizeSvg(svg.markup()) + cap + "</figure>";
    }
    if (block instanceof ExportBlock.PageBreakBlock || block instanceof ExportBlock.SlideBreakBlock) {
      return "<div class=\"pe-page-break\" aria-hidden=\"true\"></div>";
    }
    return "";
  }

  public static String build(ExportDocument document, PdfExportOptions options) {
    ExportDocument valid = ExportDocumentValidator.assertValid(document);
    PdfExportOptions opts = options != null ? options : PdfExportOptions.defaults();
    ExportResolvedTheme theme = ExportResolvedTheme.resolve(valid.theme());

    String size = opts.pdfSize() != null ? opts.pdfSize()
        : (valid.page() != null && valid.page().pdfSize() != null ? valid.page().pdfSize() : "letter");
    String orientation = opts.orientation() != null ? opts.orientation()
        : (valid.page() != null && valid.page().orientation() != null ? valid.page().orientation() : "portrait");
    ExportMargins margins = valid.page() != null && valid.page().marginsPt() != null
        ? valid.page().marginsPt()
        : ExportMargins.uniform(36);
    boolean repeatHeaders = opts.repeatTableHeaders()
        && (valid.page() == null || !Boolean.FALSE.equals(valid.page().repeatTableHeaders()));
    String locale = valid.locale() != null ? valid.locale() : "en-US";

    List<String> metaParts = new ArrayList<>();
    if (valid.author() != null && !valid.author().isBlank()) metaParts.add(valid.author());
    if (valid.createdAt() != null && valid.createdAt().length() >= 10) metaParts.add(valid.createdAt().substring(0, 10));

    StringBuilder sectionsHtml = new StringBuilder();
    for (ExportSection sec : valid.sections()) {
      String breakClass = Boolean.TRUE.equals(sec.pageBreakBefore()) ? " pe-break-before" : "";
      sectionsHtml.append("<section class=\"pe-section").append(breakClass).append("\">");
      if (sec.title() != null) sectionsHtml.append("<h2 class=\"pe-section-title\">").append(escapeHtml(sec.title())).append("</h2>");
      if (sec.subtitle() != null) sectionsHtml.append("<p class=\"pe-section-subtitle\">").append(escapeHtml(sec.subtitle())).append("</p>");
      for (ExportBlock b : sec.blocks()) {
        sectionsHtml.append(renderBlock(b, locale, repeatHeaders)).append('\n');
      }
      sectionsHtml.append("</section>\n");
    }

    String fontStack = valid.theme() != null && valid.theme().fontFamily() != null
        ? valid.theme().fontFamily()
        : theme.fontFamily() + ", system-ui, sans-serif";
    String headerBar = valid.page() != null && valid.page().headerText() != null
        ? "<div class=\"pe-running-header\">" + escapeHtml(valid.page().headerText()) + "</div>"
        : "";
    String footerBar = valid.page() != null && valid.page().footerText() != null
        ? "<footer class=\"pe-running-footer\">" + escapeHtml(valid.page().footerText()) + "</footer>"
        : "";
    String subtitleHtml = valid.subtitle() != null
        ? "<p class=\"pe-doc-subtitle\">" + escapeHtml(valid.subtitle()) + "</p>"
        : "";
    String metaHtml = !metaParts.isEmpty()
        ? "<p class=\"pe-doc-meta\">" + escapeHtml(String.join("  |  ", metaParts)) + "</p>"
        : "";

    return """
        <!doctype html>
        <html lang="%s" data-theme="%s">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1" />
          <title>%s</title>
          <style>
            @page { size: %s %s; margin: %.1fpt %.1fpt %.1fpt %.1fpt; }
            :root {
              --pe-bg: #%s; --pe-surface: #%s; --pe-surface-alt: #%s;
              --pe-text: #%s; --pe-muted: #%s; --pe-border: #%s;
              --pe-accent: #%s; --pe-positive: #%s; --pe-negative: #%s;
              --pe-warning: #%s; --pe-head-bg: #%s; --pe-head-text: #%s;
            }
            * { box-sizing: border-box; print-color-adjust: exact; -webkit-print-color-adjust: exact; }
            body { margin: 0; padding: 24px 32px; background: var(--pe-bg); color: var(--pe-text); font-family: %s; line-height: 1.5; }
            .pe-running-header, .pe-running-footer { font-size: 11px; color: var(--pe-muted); }
            .pe-doc-header { border-top: 4px solid var(--pe-accent); padding: 14px 0 12px; margin-bottom: 20px; border-bottom: 1px solid var(--pe-border); }
            .pe-doc-title { margin: 0; font-size: 24px; }
            .pe-doc-subtitle { margin: 6px 0 0; font-size: 14px; color: var(--pe-muted); }
            .pe-doc-meta { margin: 8px 0 0; font-size: 12px; color: var(--pe-accent); font-weight: 600; }
            .pe-section { margin-bottom: 24px; }
            .pe-break-before, .pe-page-break { break-before: page; page-break-before: always; }
            .pe-callout { margin: 0 0 12px; padding: 10px 14px; background: var(--pe-surface); border: 1px solid var(--pe-border); border-left: 4px solid var(--pe-accent); border-radius: 6px; break-inside: avoid; }
            .pe-kpi-row { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 10px; margin: 12px 0; break-inside: avoid; }
            .pe-kpi-card { padding: 10px 12px; background: var(--pe-surface); border: 1px solid var(--pe-border); border-radius: 6px; }
            .pe-table { width: 100%%; border-collapse: collapse; font-size: 12px; }
            .pe-repeat-head { display: table-header-group; }
            .pe-table th { background: var(--pe-head-bg); color: var(--pe-head-text); padding: 7px 10px; }
            .pe-table td { padding: 6px 10px; border-bottom: 1px solid var(--pe-border); }
            .pe-table tfoot td { font-weight: 700; border-top: 2px solid var(--pe-accent); background: var(--pe-surface); }
            .pe-align-left { text-align: left; } .pe-align-center { text-align: center; } .pe-align-right { text-align: right; }
          </style>
        </head>
        <body>
          %s
          <header class="pe-doc-header"><h1 class="pe-doc-title">%s</h1>%s%s</header>
          <main>%s</main>
          %s
        </body>
        </html>""".formatted(
        escapeHtml(locale), theme.dark() ? "dark" : "light", escapeHtml(valid.title()),
        escapeHtml(size), escapeHtml(orientation), margins.top(), margins.right(), margins.bottom(), margins.left(),
        theme.background(), theme.surface(), theme.surfaceAlt(),
        theme.text(), theme.mutedText(), theme.border(),
        theme.accent(), theme.positive(), theme.negative(),
        theme.warning(), theme.tableHeaderBg(), theme.tableHeaderText(),
        escapeHtml(fontStack),
        headerBar, escapeHtml(valid.title()), subtitleHtml, metaHtml, sectionsHtml.toString(), footerBar
    );
  }
}
