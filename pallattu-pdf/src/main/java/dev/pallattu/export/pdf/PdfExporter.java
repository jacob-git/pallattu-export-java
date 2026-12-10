package dev.pallattu.export.pdf;

import dev.pallattu.export.core.ExportArtifact;
import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportDocumentValidator;
import dev.pallattu.export.core.ExportMargins;
import dev.pallattu.export.core.ExportMediaSupport;
import dev.pallattu.export.core.ExportResolvedTheme;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.core.ExportValueFormatter;
import dev.pallattu.export.pdf.PdfCore.PdfDocumentWriter;
import dev.pallattu.export.pdf.PdfCore.PdfImageData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PdfExporter {
  public static final String STANDARD = "ISO-32000";
  static final String PDF_MIME = "application/pdf";

  private static final String FONT_REG = "F1";
  private static final String FONT_BOLD = "F2";
  private static final String FONT_ITALIC = "F3";

  private record ResolvedMedia(String xObjectName, int width, int height) {}

  private record OutlineSpec(String title, int pageIndex, double pageHeightPt) {}

  private static final class PageDraft {
    final List<String> cmds = new ArrayList<>();
    final Set<String> usedImages = new LinkedHashSet<>();
    boolean hasBodyContent;
  }

  private PdfExporter() {}

  public static ExportArtifact export(ExportDocument document) {
    return export(document, PdfExportOptions.defaults());
  }

  public static ExportArtifact export(ExportDocument document, PdfExportOptions options) {
    ExportDocument valid = ExportDocumentValidator.assertValid(document);
    PdfExportOptions opts = options != null ? options : PdfExportOptions.defaults();
    Builder builder = new Builder(valid, opts);
    builder.prepareMedia();
    byte[] bytes = builder.build();
    String fileName = ExportValueFormatter.defaultFileName(valid.title(), "pdf", opts.fileName());
    return new ExportArtifact("pdf", PDF_MIME, fileName, bytes, builder.pages.size());
  }

  public static String buildPrintHtml(ExportDocument document) {
    return buildPrintHtml(document, PdfExportOptions.defaults());
  }

  public static String buildPrintHtml(ExportDocument document, PdfExportOptions options) {
    return PrintHtmlComposer.build(document, options);
  }

  private static final class Builder {
    private final ExportDocument doc;
    private final ExportResolvedTheme theme;
    private final double pageW;
    private final double pageH;
    private final double marginTop;
    private final double marginRight;
    private final double marginBottom;
    private final double marginLeft;
    private final double contentW;
    private final double contentTop;
    private final double contentBottom;
    private final String locale;
    private final boolean repeatHeaders;
    private final boolean showPageNumbers;
    final List<PageDraft> pages = new ArrayList<>();
    private final List<OutlineSpec> outlines = new ArrayList<>();
    private final Map<ExportBlock, ResolvedMedia> resolvedMedia = new HashMap<>();
    private final Map<String, Integer> imageObjectIds = new LinkedHashMap<>();
    private final PdfDocumentWriter writer = new PdfDocumentWriter();
    private double cursorY;

    Builder(ExportDocument doc, PdfExportOptions opts) {
      this.doc = doc;
      this.theme = ExportResolvedTheme.resolve(doc.theme());
      String size = opts.pdfSize() != null ? opts.pdfSize()
          : (doc.page() != null && doc.page().pdfSize() != null ? doc.page().pdfSize() : "letter");
      String orientation = opts.orientation() != null ? opts.orientation()
          : (doc.page() != null && doc.page().orientation() != null ? doc.page().orientation() : "portrait");
      double baseW = "a4".equals(size) ? 595.28 : 612.0;
      double baseH = "a4".equals(size) ? 841.89 : 792.0;
      this.pageW = "landscape".equals(orientation) ? baseH : baseW;
      this.pageH = "landscape".equals(orientation) ? baseW : baseH;

      ExportMargins m = doc.page() != null ? doc.page().marginsPt() : null;
      this.marginTop = m != null ? m.top() : 44.0;
      this.marginRight = m != null ? m.right() : 44.0;
      this.marginBottom = m != null ? m.bottom() : 44.0;
      this.marginLeft = m != null ? m.left() : 44.0;
      this.contentW = Math.max(120.0, this.pageW - this.marginLeft - this.marginRight);
      boolean hasHeader = doc.page() != null && doc.page().headerText() != null && !doc.page().headerText().isEmpty();
      this.contentTop = this.marginTop + (hasHeader ? 20.0 : 0.0);
      this.showPageNumbers = opts.showPageNumbers() || (doc.page() != null && Boolean.TRUE.equals(doc.page().showPageNumbers()));
      boolean hasFooter = (doc.page() != null && doc.page().footerText() != null && !doc.page().footerText().isEmpty()) || this.showPageNumbers;
      this.contentBottom = this.pageH - this.marginBottom - (hasFooter ? 22.0 : 0.0);
      this.locale = doc.locale() != null ? doc.locale() : "en-US";
      this.repeatHeaders = opts.repeatTableHeaders() && (doc.page() == null || !Boolean.FALSE.equals(doc.page().repeatTableHeaders()));
    }

    private double py(double topY) {
      return pageH - topY;
    }

    private void drawRect(PageDraft page, double x, double topY, double w, double h, String fillHex, String strokeHex, double lineWidth) {
      double bottomY = py(topY + h);
      StringBuilder cmd = new StringBuilder("q ");
      if (fillHex != null) cmd.append(PdfCore.hexToPdfRgb(fillHex)).append(" rg ");
      if (strokeHex != null) cmd.append(PdfCore.hexToPdfRgb(strokeHex)).append(String.format(Locale.ROOT, " RG %.2f w ", lineWidth));
      cmd.append(String.format(Locale.ROOT, "%.2f %.2f %.2f %.2f re ", x, bottomY, w, h));
      cmd.append(fillHex != null && strokeHex != null ? "B Q" : (fillHex != null ? "f Q" : "S Q"));
      page.cmds.add(cmd.toString());
    }

    private void drawTextLine(
        PageDraft page, String text, double x, double baselineTopY, String font, double sizePt,
        String colorHex, String align, double boxWidth
    ) {
      double drawX = x;
      if (align != null && !"left".equals(align) && boxWidth > 0) {
        double textW = PdfCore.measureTextWidthPt(text, sizePt, FONT_BOLD.equals(font));
        if ("center".equals(align)) drawX = x + Math.max(0.0, (boxWidth - textW) / 2.0);
        else if ("right".equals(align)) drawX = x + Math.max(0.0, boxWidth - textW);
      }
      double y = py(baselineTopY);
      page.cmds.add(String.format(
          Locale.ROOT,
          "BT /%s %.1f Tf %s rg 1 0 0 1 %.2f %.2f Tm (%s) Tj ET",
          font, sizePt, PdfCore.hexToPdfRgb(colorHex), drawX, y, PdfCore.escapePdfString(text)
      ));
    }

    private PageDraft startPage() {
      PageDraft page = new PageDraft();
      if (!"FFFFFF".equals(theme.background())) {
        drawRect(page, 0, 0, pageW, pageH, theme.background(), null, 0);
      }
      pages.add(page);
      cursorY = contentTop;
      return page;
    }

    private PageDraft currentPage() {
      return pages.isEmpty() ? startPage() : pages.get(pages.size() - 1);
    }

    private PageDraft ensureSpace(double neededH) {
      PageDraft page = currentPage();
      if (cursorY + neededH <= contentBottom || !page.hasBodyContent) {
        return page;
      }
      return startPage();
    }

    void prepareMedia() {
      Map<String, ResolvedMedia> dedupe = new HashMap<>();
      for (ExportSection sec : doc.sections()) {
        for (ExportBlock block : sec.blocks()) {
          byte[] rawBytes = null;
          String mimeType = null;
          if (block instanceof ExportBlock.ImageBlock img) {
            if (img.bytes() != null && img.bytes().length > 0) {
              rawBytes = img.bytes();
              mimeType = img.mimeType() != null ? img.mimeType() : "image/png";
            } else if (img.dataUrl() != null) {
              var parsed = ExportMediaSupport.parseImageDataUrl(img.dataUrl());
              if (parsed != null) {
                rawBytes = parsed.bytes();
                mimeType = parsed.mimeType();
              }
            }
          } else if (block instanceof ExportBlock.SvgBlock svg && svg.pngFallbackDataUrl() != null) {
            var parsed = ExportMediaSupport.parseImageDataUrl(svg.pngFallbackDataUrl());
            if (parsed != null) {
              rawBytes = parsed.bytes();
              mimeType = parsed.mimeType();
            }
          }
          if (rawBytes == null) continue;
          PdfImageData prepared = PdfCore.preparePdfImage(rawBytes, mimeType);
          if (prepared == null) continue;

          int width = prepared instanceof PdfCore.JpegImage j ? j.width()
              : (prepared instanceof PdfCore.PngDirectImage p ? p.width() : ((PdfCore.RawRgbImage) prepared).width());
          int height = prepared instanceof PdfCore.JpegImage j ? j.height()
              : (prepared instanceof PdfCore.PngDirectImage p ? p.height() : ((PdfCore.RawRgbImage) prepared).height());
          int rawLen = prepared instanceof PdfCore.JpegImage j ? j.bytes().length
              : (prepared instanceof PdfCore.PngDirectImage p ? p.idatBytes().length : ((PdfCore.RawRgbImage) prepared).rgbBytes().length);
          String key = prepared.getClass().getSimpleName() + ":" + width + "x" + height + ":" + rawLen;

          ResolvedMedia existing = dedupe.get(key);
          if (existing != null) {
            resolvedMedia.put(block, existing);
          } else {
            int objId = writer.registerImage(prepared);
            String name = "Im" + (imageObjectIds.size() + 1);
            imageObjectIds.put(name, objId);
            ResolvedMedia entry = new ResolvedMedia(name, width, height);
            dedupe.put(key, entry);
            resolvedMedia.put(block, entry);
          }
        }
      }
    }

    private void addDocumentHeader() {
      PageDraft page = startPage();
      drawRect(page, 0, 0, pageW, 6, theme.accent(), null, 0);
      outlines.add(new OutlineSpec(doc.title(), 0, pageH));

      double y = cursorY + 18;
      for (String line : PdfCore.wrapPdfText(doc.title(), contentW, 22, true)) {
        drawTextLine(page, line, marginLeft, y, FONT_BOLD, 22, theme.text(), "left", 0);
        y += 26;
      }
      if (doc.subtitle() != null && !doc.subtitle().isEmpty()) {
        for (String line : PdfCore.wrapPdfText(doc.subtitle(), contentW, 12, false)) {
          drawTextLine(page, line, marginLeft, y, FONT_REG, 12, theme.mutedText(), "left", 0);
          y += 16;
        }
      }
      List<String> meta = new ArrayList<>();
      if (doc.author() != null && !doc.author().isBlank()) meta.add(doc.author());
      if (doc.createdAt() != null && doc.createdAt().length() >= 10) meta.add(doc.createdAt().substring(0, 10));
      if (!meta.isEmpty()) {
        drawTextLine(page, String.join("  |  ", meta), marginLeft, y + 2, FONT_REG, 9.5, theme.accent(), "left", 0);
        y += 16;
      }
      drawRect(page, marginLeft, y + 2, contentW, 1, theme.border(), null, 0);
      cursorY = y + 16;
    }

    private void addHeading(ExportBlock.HeadingBlock h) {
      double size = h.level() == 1 ? 16.0 : (h.level() == 2 ? 13.5 : 11.5);
      double lineH = size * 1.35;
      List<String> lines = PdfCore.wrapPdfText(h.text(), contentW, size, true);
      double totalH = lines.size() * lineH + 6;
      PageDraft page = ensureSpace(totalH);
      double y = cursorY + size;
      for (String line : lines) {
        drawTextLine(page, line, marginLeft, y, FONT_BOLD, size, theme.text(), "left", 0);
        y += lineH;
      }
      page.hasBodyContent = true;
      cursorY += totalH + 4;
    }

    private void addText(ExportBlock.TextBlock block) {
      String variant = block.variant() != null ? block.variant() : "paragraph";
      boolean bullets = "bullets".equals(variant);
      boolean callout = "callout".equals(variant);
      double size = 10.5;
      double lineH = 14.5;
      List<String> items = bullets && block.items() != null ? block.items() : List.of(block.text() != null ? block.text() : "");
      double indent = bullets ? 16.0 : (callout ? 14.0 : 0.0);
      double maxW = contentW - indent - (callout ? 12.0 : 0.0);

      List<List<String>> groups = new ArrayList<>(items.size());
      int totalLines = 0;
      for (String item : items) {
        var wrapped = PdfCore.wrapPdfText(item, maxW, size, false);
        groups.add(wrapped);
        totalLines += wrapped.size();
      }
      double padY = callout ? 16.0 : 4.0;
      double boxH = totalLines * lineH + padY;

      PageDraft page = ensureSpace(boxH);
      if (callout) {
        String toneHex = "positive".equals(block.tone()) ? theme.positive()
            : "negative".equals(block.tone()) ? theme.negative()
                : "warning".equals(block.tone()) ? theme.warning() : theme.accent();
        drawRect(page, marginLeft, cursorY, contentW, boxH, theme.surface(), theme.border(), 0.75);
        drawRect(page, marginLeft, cursorY, 3.5, boxH, toneHex, null, 0);
      }

      double y = cursorY + (callout ? 17.0 : 11.0);
      for (List<String> group : groups) {
        for (int i = 0; i < group.size(); i++) {
          if (bullets && i == 0) {
            drawTextLine(page, "\u2022", marginLeft + 6, y, FONT_BOLD, size, theme.accent(), "left", 0);
          }
          drawTextLine(page, group.get(i), marginLeft + indent, y, FONT_REG, size, theme.text(), "left", 0);
          y += lineH;
        }
      }
      page.hasBodyContent = true;
      cursorY += boxH + 8;
    }

    private void addKpiRow(ExportBlock.KpiRowBlock kpi) {
      double cardH = 58.0;
      double gap = 10.0;
      int count = kpi.items().size();
      double cardW = (contentW - gap * (count - 1)) / count;
      PageDraft page = ensureSpace(cardH);

      for (int i = 0; i < count; i++) {
        var item = kpi.items().get(i);
        double x = marginLeft + i * (cardW + gap);
        drawRect(page, x, cursorY, cardW, cardH, theme.surface(), theme.border(), 0.75);
        drawTextLine(page, item.label(), x + 10, cursorY + 15, FONT_REG, 8.5, theme.mutedText(), "left", 0);
        drawTextLine(page, item.value(), x + 10, cursorY + 34, FONT_BOLD, 15.0, theme.text(), "left", 0);
        if (item.delta() != null && !item.delta().isEmpty()) {
          String deltaColor = "positive".equals(item.tone()) ? theme.positive()
              : "negative".equals(item.tone()) ? theme.negative() : theme.mutedText();
          drawTextLine(page, item.delta(), x + 10, cursorY + 49, FONT_BOLD, 8.5, deltaColor, "left", 0);
        }
      }
      page.hasBodyContent = true;
      cursorY += cardH + 10;
    }

    private double drawTableRow(
        PageDraft page, Map<String, Object> row, ExportBlock.TableBlock tbl, double[] colWidths,
        double topY, String fillHex, String textHex, boolean bold, boolean isHeader, String topAccentHex
    ) {
      double fontSize = bold ? 9.0 : 8.5;
      List<List<String>> cellLines = new ArrayList<>(tbl.columns().size());
      int maxLines = 1;
      for (int c = 0; c < tbl.columns().size(); c++) {
        var col = tbl.columns().get(c);
        String raw = isHeader ? col.label() : ExportValueFormatter.formatTableCellValue(row.get(col.key()), col.format(), locale);
        var wrapped = PdfCore.wrapPdfText(raw, Math.max(24.0, colWidths[c] - 12.0), fontSize, bold);
        cellLines.add(wrapped);
        if (wrapped.size() > maxLines) maxLines = wrapped.size();
      }
      double rowH = maxLines * 11.5 + 10.0;

      drawRect(page, marginLeft, topY, contentW, rowH, fillHex, theme.border(), 0.5);
      if (topAccentHex != null) drawRect(page, marginLeft, topY, contentW, 1.5, topAccentHex, null, 0);

      double colX = marginLeft;
      for (int c = 0; c < tbl.columns().size(); c++) {
        var col = tbl.columns().get(c);
        double textY = topY + 13.0;
        for (String line : cellLines.get(c)) {
          drawTextLine(
              page, line, colX + 6.0, textY, bold ? FONT_BOLD : FONT_REG,
              fontSize, textHex, col.align(), colWidths[c] - 12.0
          );
          textY += 11.5;
        }
        colX += colWidths[c];
      }
      return rowH;
    }

    private void addTable(ExportBlock.TableBlock tbl) {
      int nCols = tbl.columns().size();
      double[] colWidths = new double[nCols];
      double weightSum = 0.0;
      for (var c : tbl.columns()) weightSum += (c.widthRatio() != null && c.widthRatio() > 0) ? c.widthRatio() : 1.0;
      if (weightSum <= 0) weightSum = 1.0;
      for (int i = 0; i < nCols; i++) {
        var c = tbl.columns().get(i);
        double w = (c.widthRatio() != null && c.widthRatio() > 0) ? c.widthRatio() : 1.0;
        colWidths[i] = (contentW * w) / weightSum;
      }

      if (tbl.caption() != null && !tbl.caption().isEmpty()) {
        PageDraft capPage = ensureSpace(44);
        drawTextLine(capPage, tbl.caption(), marginLeft, cursorY + 11, FONT_BOLD, 9.5, theme.mutedText(), "left", 0);
        cursorY += 16;
      }

      PageDraft page = ensureSpace(44);
      page.hasBodyContent = true;
      cursorY += drawTableRow(page, Map.of(), tbl, colWidths, cursorY, theme.tableHeaderBg(), theme.tableHeaderText(), true, true, null);

      for (int r = 0; r < tbl.rows().size(); r++) {
        Map<String, Object> row = tbl.rows().get(r);
        double estH = 22.0;
        if (cursorY + estH > contentBottom && page.hasBodyContent) {
          page = startPage();
          page.hasBodyContent = true;
          if (repeatHeaders) {
            cursorY += drawTableRow(page, Map.of(), tbl, colWidths, cursorY, theme.tableHeaderBg(), theme.tableHeaderText(), true, true, null);
          }
        }
        String fillHex = (r % 2 == 1) ? theme.surfaceAlt() : theme.background();
        cursorY += drawTableRow(page, row, tbl, colWidths, cursorY, fillHex, theme.text(), false, false, null);
      }

      if (tbl.totalsRow() != null) {
        if (cursorY + 24.0 > contentBottom && page.hasBodyContent) {
          page = startPage();
          page.hasBodyContent = true;
          if (repeatHeaders) {
            cursorY += drawTableRow(page, Map.of(), tbl, colWidths, cursorY, theme.tableHeaderBg(), theme.tableHeaderText(), true, true, null);
          }
        }
        cursorY += drawTableRow(page, tbl.totalsRow(), tbl, colWidths, cursorY, theme.surface(), theme.text(), true, false, theme.accent());
      }
      cursorY += 10;
    }

    private void addMediaBlock(ExportBlock block, String alt, String caption, String fit) {
      ResolvedMedia media = resolvedMedia.get(block);
      double captionH = caption != null && !caption.isEmpty() ? 16.0 : 0.0;
      if (media == null) {
        PageDraft page = ensureSpace(52 + captionH);
        drawRect(page, marginLeft, cursorY, contentW, 44, theme.surface(), theme.border(), 0.75);
        drawTextLine(page, "Graphic: " + alt, marginLeft, cursorY + 25, FONT_BOLD, 10, theme.mutedText(), "center", contentW);
        page.hasBodyContent = true;
        cursorY += 54;
        return;
      }

      double maxH = 220.0;
      double scaleX = contentW / media.width();
      double scaleY = maxH / media.height();
      double rawScale = "cover".equals(fit) ? Math.max(scaleX, scaleY) : Math.min(scaleX, scaleY);
      double scale = "scaleDown".equals(fit) ? Math.min(1.0, rawScale) : rawScale;
      double drawW = Math.min(contentW, media.width() * scale);
      double drawH = Math.min(maxH, media.height() * scale);
      double xOffset = (contentW - drawW) / 2.0;

      PageDraft page = ensureSpace(drawH + captionH + 8);
      page.usedImages.add(media.xObjectName());
      double drawX = marginLeft + xOffset;
      double drawY = py(cursorY + drawH);
      page.cmds.add(String.format(Locale.ROOT, "q %.2f 0 0 %.2f %.2f %.2f cm /%s Do Q", drawW, drawH, drawX, drawY, media.xObjectName()));
      cursorY += drawH;
      if (captionH > 0) {
        drawTextLine(page, caption, marginLeft, cursorY + 12, FONT_ITALIC, 8.5, theme.mutedText(), "center", contentW);
        cursorY += captionH;
      }
      page.hasBodyContent = true;
      cursorY += 10;
    }

    private void processBlock(ExportBlock block) {
      if (block instanceof ExportBlock.HeadingBlock h) addHeading(h);
      else if (block instanceof ExportBlock.TextBlock t) addText(t);
      else if (block instanceof ExportBlock.KpiRowBlock k) addKpiRow(k);
      else if (block instanceof ExportBlock.TableBlock tbl) addTable(tbl);
      else if (block instanceof ExportBlock.ImageBlock img) addMediaBlock(img, img.alt(), img.caption(), img.fit());
      else if (block instanceof ExportBlock.SvgBlock svg) addMediaBlock(svg, svg.alt(), svg.caption(), "contain");
      else if (block instanceof ExportBlock.PageBreakBlock || block instanceof ExportBlock.SlideBreakBlock) {
        if (currentPage().hasBodyContent) startPage();
      }
    }

    private void stampRunningHeadersAndFooters() {
      int total = pages.size();
      String headerText = doc.page() != null ? doc.page().headerText() : null;
      String footerText = doc.page() != null ? doc.page().footerText() : null;
      boolean hasHeader = headerText != null && !headerText.isEmpty();
      boolean hasFooter = footerText != null && !footerText.isEmpty();
      if (!hasHeader && !hasFooter && !showPageNumbers) return;

      for (int i = 0; i < total; i++) {
        PageDraft page = pages.get(i);
        if (hasHeader) {
          drawTextLine(page, headerText, marginLeft, Math.max(16.0, marginTop - 8.0), FONT_REG, 8.5, theme.mutedText(), "left", 0);
        }
        double footerY = pageH - Math.max(16.0, marginBottom - 12.0);
        if (hasFooter) {
          drawTextLine(page, footerText, marginLeft, footerY, FONT_REG, 8.5, theme.mutedText(), "left", 0);
        }
        if (showPageNumbers) {
          drawTextLine(page, "Page " + (i + 1) + " of " + total, marginLeft, footerY, FONT_REG, 8.5, theme.mutedText(), "right", contentW);
        }
      }
    }

    byte[] build() {
      int catalogId = writer.allocId();
      int infoId = writer.allocId();
      int pagesId = writer.allocId();
      int f1Id = writer.allocId();
      int f2Id = writer.allocId();
      int f3Id = writer.allocId();

      addDocumentHeader();
      for (int idx = 0; idx < doc.sections().size(); idx++) {
        ExportSection sec = doc.sections().get(idx);
        if (Boolean.TRUE.equals(sec.pageBreakBefore()) && currentPage().hasBodyContent) startPage();
        PageDraft page = ensureSpace(40);
        outlines.add(new OutlineSpec(sec.title() != null ? sec.title() : "Section " + (idx + 1), pages.size() - 1, pageH));

        if (sec.title() != null && !sec.title().isEmpty()) {
          for (String line : PdfCore.wrapPdfText(sec.title(), contentW, 14, true)) {
            page = ensureSpace(20);
            drawTextLine(page, line, marginLeft, cursorY + 14, FONT_BOLD, 14, theme.text(), "left", 0);
            cursorY += 18;
          }
        }
        if (sec.subtitle() != null && !sec.subtitle().isEmpty()) {
          for (String line : PdfCore.wrapPdfText(sec.subtitle(), contentW, 10, false)) {
            page = ensureSpace(15);
            drawTextLine(page, line, marginLeft, cursorY + 10, FONT_REG, 10, theme.mutedText(), "left", 0);
            cursorY += 14;
          }
        }
        if ((sec.title() != null && !sec.title().isEmpty()) || (sec.subtitle() != null && !sec.subtitle().isEmpty())) {
          cursorY += 6;
          page.hasBodyContent = true;
        }
        for (ExportBlock b : sec.blocks()) processBlock(b);
        cursorY += 6;
      }

      stampRunningHeadersAndFooters();

      writer.addTextObject(f1Id, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>");
      writer.addTextObject(f2Id, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>");
      writer.addTextObject(f3Id, "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Oblique /Encoding /WinAnsiEncoding >>");

      List<Integer> pageIds = new ArrayList<>(pages.size());
      for (PageDraft page : pages) {
        int contentId = writer.allocId();
        int pageId = writer.allocId();
        pageIds.add(pageId);
        writer.addStreamObject(contentId, "", PdfCore.latin1(String.join("\n", page.cmds)));

        StringBuilder xObjs = new StringBuilder();
        for (String name : page.usedImages) {
          if (!xObjs.isEmpty()) xObjs.append(' ');
          xObjs.append('/').append(name).append(' ').append(imageObjectIds.get(name)).append(" 0 R");
        }
        String xObjDict = !xObjs.isEmpty() ? " /XObject << " + xObjs + " >>" : "";
        writer.addTextObject(pageId, String.format(
            Locale.ROOT,
            "<< /Type /Page /Parent %d 0 R /MediaBox [0 0 %.2f %.2f] /Resources << /Font << /%s %d 0 R /%s %d 0 R /%s %d 0 R >>%s >> /Contents %d 0 R >>",
            pagesId, pageW, pageH, FONT_REG, f1Id, FONT_BOLD, f2Id, FONT_ITALIC, f3Id, xObjDict, contentId
        ));
      }

      String kids = String.join(" ", pageIds.stream().map(id -> id + " 0 R").toList());
      writer.addTextObject(pagesId, "<< /Type /Pages /Kids [" + kids + "] /Count " + pageIds.size() + " >>");

      String outlinesEntry = "";
      if (!outlines.isEmpty()) {
        int outlineRootId = writer.allocId();
        int[] itemIds = new int[outlines.size()];
        for (int i = 0; i < outlines.size(); i++) itemIds[i] = writer.allocId();
        writer.addTextObject(outlineRootId, "<< /Type /Outlines /First " + itemIds[0] + " 0 R /Last " + itemIds[itemIds.length - 1] + " 0 R /Count " + itemIds.length + " >>");
        for (int i = 0; i < outlines.size(); i++) {
          OutlineSpec item = outlines.get(i);
          int targetPageId = pageIds.get(Math.min(item.pageIndex(), pageIds.size() - 1));
          String prev = i > 0 ? " /Prev " + itemIds[i - 1] + " 0 R" : "";
          String next = i < outlines.size() - 1 ? " /Next " + itemIds[i + 1] + " 0 R" : "";
          writer.addTextObject(itemIds[i], String.format(
              Locale.ROOT,
              "<< /Title (%s) /Parent %d 0 R%s%s /Dest [%d 0 R /FitH %.2f] >>",
              PdfCore.escapePdfString(item.title()), outlineRootId, prev, next, targetPageId, item.pageHeightPt()
          ));
        }
        outlinesEntry = " /Outlines " + outlineRootId + " 0 R";
      }

      String langEntry = doc.locale() != null ? " /Lang (" + PdfCore.escapePdfString(doc.locale()) + ")" : "";
      writer.addTextObject(catalogId, "<< /Type /Catalog /Pages " + pagesId + " 0 R" + outlinesEntry + langEntry + " >>");

      String author = doc.author() != null ? doc.author() : "Pallattu Export";
      writer.addTextObject(infoId, "<< /Title (" + PdfCore.escapePdfString(doc.title())
          + ") /Author (" + PdfCore.escapePdfString(author)
          + ") /Creator (Pallattu Export) /Producer (Pallattu Export ISO 32000) >>");

      return writer.finish(catalogId, infoId);
    }
  }
}
