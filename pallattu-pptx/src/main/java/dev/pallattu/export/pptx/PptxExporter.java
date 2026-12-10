package dev.pallattu.export.pptx;

import static dev.pallattu.export.pptx.PptxShapes.EMU_PER_INCH;
import static dev.pallattu.export.pptx.PptxShapes.EMU_PER_PT;

import dev.pallattu.export.core.ExportArtifact;
import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportDocument;
import dev.pallattu.export.core.ExportDocumentValidator;
import dev.pallattu.export.core.ExportMediaSupport;
import dev.pallattu.export.core.ExportResolvedTheme;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.core.ExportValueFormatter;
import dev.pallattu.export.pptx.PptxPackageXml.ImageRel;
import dev.pallattu.export.pptx.PptxPackageXml.MediaEntry;
import dev.pallattu.export.pptx.PptxPackageXml.SlideDraft;
import dev.pallattu.export.pptx.PptxShapes.PaddingEmu;
import dev.pallattu.export.pptx.PptxShapes.SlideRect;
import dev.pallattu.export.pptx.PptxShapes.TextParagraphSpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PptxExporter {
  public static final String STANDARD = "ECMA-376";
  static final String PPTX_MIME =
      "application/vnd.openxmlformats-officedocument.presentationml.presentation";

  private static final int SLIDE_HEIGHT_EMU = 6858000;
  private static final int MARGIN_X = (int) Math.round(0.6 * EMU_PER_INCH);
  private static final int MARGIN_TOP = (int) Math.round(0.5 * EMU_PER_INCH);
  private static final int FOOTER_Y = SLIDE_HEIGHT_EMU - (int) Math.round(0.45 * EMU_PER_INCH);
  private static final int CONTENT_BOTTOM = FOOTER_Y - (int) Math.round(0.18 * EMU_PER_INCH);
  private static final int BLOCK_GAP = (int) Math.round(0.18 * EMU_PER_INCH);
  private static final int TABLE_ROW_EMU = (int) Math.round(0.36 * EMU_PER_INCH);

  private PptxExporter() {}

  public static ExportArtifact export(ExportDocument document) {
    return export(document, PptxExportOptions.defaults());
  }

  public static ExportArtifact export(ExportDocument document, PptxExportOptions options) {
    ExportDocument valid = ExportDocumentValidator.assertValid(document);
    PptxExportOptions opts = options != null ? options : PptxExportOptions.defaults();
    Builder builder = new Builder(valid, opts);
    byte[] bytes = builder.build();
    String fileName = ExportValueFormatter.defaultFileName(valid.title(), "pptx", opts.fileName());
    return new ExportArtifact("pptx", PPTX_MIME, fileName, bytes, builder.slides.size());
  }

  private static final class Builder {
    private final ExportDocument doc;
    private final PptxExportOptions opts;
    private final ExportResolvedTheme theme;
    private final int slideWidth;
    private final String slideSizeType;
    private final int contentWidth;
    private final String locale;
    private final boolean repeatHeaders;
    private final boolean includeNotes;
    private final List<MediaEntry> mediaEntries = new ArrayList<>();
    private final Map<String, MediaEntry> mediaByKey = new HashMap<>();
    final List<SlideDraft> slides = new ArrayList<>();
    private int nextShapeId = 2;
    private int cursorY = MARGIN_TOP;

    Builder(ExportDocument doc, PptxExportOptions opts) {
      this.doc = doc;
      this.opts = opts;
      this.theme = ExportResolvedTheme.resolve(doc.theme());
      String aspect = opts.slideAspect() != null
          ? opts.slideAspect()
          : (doc.page() != null && doc.page().slideAspect() != null ? doc.page().slideAspect() : "16:9");
      this.slideWidth = "4:3".equals(aspect) ? 9144000 : 12192000;
      this.slideSizeType = "4:3".equals(aspect) ? "screen4x3" : null;
      this.contentWidth = this.slideWidth - MARGIN_X * 2;
      this.locale = doc.locale() != null ? doc.locale() : "en-US";
      this.repeatHeaders = doc.page() == null || !Boolean.FALSE.equals(doc.page().repeatTableHeaders());
      this.includeNotes = opts.includeSpeakerNotes();
    }

    private int allocId() {
      return nextShapeId++;
    }

    private int estimateWrappedLines(String text, double fontSizePt, int widthEmu) {
      double usablePts = Math.max(80.0, widthEmu / (double) EMU_PER_PT - 18.0);
      int charsPerLine = Math.max(16, (int) Math.floor(usablePts / (fontSizePt * 0.56)));
      int sum = 0;
      for (String line : (text == null ? "" : text).split("\\r?\\n", -1)) {
        sum += Math.max(1, (int) Math.ceil(line.length() / (double) charsPerLine));
      }
      return sum;
    }

    private MediaEntry registerMedia(byte[] bytes, String mimeType) {
      String key = mimeType + ":" + bytes.length + ":" + (bytes[0] & 0xFF) + ":" + (bytes[bytes.length - 1] & 0xFF);
      MediaEntry existing = mediaByKey.get(key);
      if (existing != null && Arrays.equals(existing.bytes(), bytes)) {
        return existing;
      }
      String ext = "image/png".equals(mimeType) ? "png" : "jpeg";
      String fileName = "image" + (mediaEntries.size() + 1) + "." + ext;
      var dims = ExportMediaSupport.readImageDimensions(bytes, mimeType);
      MediaEntry entry = new MediaEntry(
          fileName, mimeType, bytes.clone(),
          dims != null ? dims.width() : null,
          dims != null ? dims.height() : null
      );
      mediaEntries.add(entry);
      mediaByKey.put(key, entry);
      return entry;
    }

    private SlideDraft createSlide(boolean isCover, String title, String subtitle, String notes) {
      SlideDraft slide = new SlideDraft(isCover);
      if (notes != null && !notes.isEmpty() && includeNotes) {
        slide.notesParts.add(notes);
      }
      slides.add(slide);
      cursorY = MARGIN_TOP;

      if (!isCover && ((title != null && !title.isEmpty()) || (subtitle != null && !subtitle.isEmpty()))) {
        slide.shapes.add(PptxShapes.buildAccentBarXml(
            allocId(), "Header Accent", new SlideRect(0, 0, slideWidth, 68580), theme.accent()
        ));
        List<TextParagraphSpec> pars = new ArrayList<>();
        boolean hasSub = subtitle != null && !subtitle.isEmpty();
        if (title != null && !title.isEmpty()) {
          pars.add(new TextParagraphSpec(title, false, true, false, 21.0, theme.text(), "left", hasSub ? 3.0 : 0.0));
        }
        if (hasSub) {
          pars.add(new TextParagraphSpec(subtitle, false, false, false, 11.5, theme.mutedText(), "left", null));
        }
        int headerHeight = (title != null && !title.isEmpty() && hasSub)
            ? (int) Math.round(0.86 * EMU_PER_INCH)
            : (int) Math.round(0.56 * EMU_PER_INCH);
        slide.shapes.add(PptxShapes.buildTextBoxXml(
            allocId(), "Slide Title", new SlideRect(MARGIN_X, cursorY, contentWidth, headerHeight),
            theme.fontFamily(), pars, null, null, 0.0, false, new PaddingEmu(0, 0, 0, 0), "t"
        ));
        cursorY += headerHeight + (int) Math.round(0.14 * EMU_PER_INCH);
      }
      return slide;
    }

    private SlideDraft ensureSpace(int requiredH, String sectionTitle) {
      SlideDraft current = slides.get(slides.size() - 1);
      if (cursorY + requiredH <= CONTENT_BOTTOM || !current.hasBodyContent) {
        return current;
      }
      String contTitle = sectionTitle != null && !sectionTitle.isEmpty() ? sectionTitle + " (cont.)" : null;
      return createSlide(false, contTitle, null, null);
    }

    private void addCoverSlide(String author) {
      SlideDraft slide = createSlide(true, null, null, doc.speakerNotes());
      int barW = (int) Math.round(0.16 * EMU_PER_INCH);
      slide.shapes.add(PptxShapes.buildAccentBarXml(
          allocId(), "Cover Accent Bar", new SlideRect(0, 0, barW, SLIDE_HEIGHT_EMU), theme.accent()
      ));

      int titleX = MARGIN_X + (int) Math.round(0.25 * EMU_PER_INCH);
      int titleW = slideWidth - titleX - MARGIN_X;
      List<TextParagraphSpec> pars = new ArrayList<>();
      pars.add(new TextParagraphSpec(doc.title(), false, true, false, 34.0, theme.text(), "left", 10.0));
      if (doc.subtitle() != null && !doc.subtitle().isEmpty()) {
        pars.add(new TextParagraphSpec(doc.subtitle(), false, false, false, 17.0, theme.mutedText(), "left", 14.0));
      }
      List<String> meta = new ArrayList<>();
      if (author != null && !author.isBlank()) meta.add(author);
      if (doc.createdAt() != null && doc.createdAt().length() >= 10) meta.add(doc.createdAt().substring(0, 10));
      if (!meta.isEmpty()) {
        pars.add(new TextParagraphSpec(String.join("  |  ", meta), false, false, false, 12.0, theme.accent(), "left", null));
      }

      slide.shapes.add(PptxShapes.buildTextBoxXml(
          allocId(), "Cover Title Block",
          new SlideRect(titleX, (int) Math.round(1.9 * EMU_PER_INCH), titleW, (int) Math.round(3.4 * EMU_PER_INCH)),
          theme.fontFamily(), pars, null, null, 0.0, false, null, "ctr"
      ));
    }

    private void addHeadingBlock(ExportBlock.HeadingBlock block, String sectionTitle) {
      double fontSizePt = block.level() == 1 ? 20.0 : (block.level() == 2 ? 16.0 : 13.5);
      int lines = estimateWrappedLines(block.text(), fontSizePt, contentWidth);
      int h = Math.max((int) Math.round(0.4 * EMU_PER_INCH), (int) Math.round((lines * fontSizePt * 1.45 + 10.0) * EMU_PER_PT));
      SlideDraft slide = ensureSpace(h, sectionTitle);
      slide.shapes.add(PptxShapes.buildTextBoxXml(
          allocId(), "Heading " + block.level(),
          new SlideRect(MARGIN_X, cursorY, contentWidth, h),
          theme.fontFamily(),
          List.of(TextParagraphSpec.of(block.text(), fontSizePt, true, theme.text(), "left")),
          null, null, 0.0, false, new PaddingEmu(0, 25000, 0, 25000), "t"
      ));
      slide.hasBodyContent = true;
      cursorY += h + (int) Math.round(0.08 * EMU_PER_INCH);
    }

    private void addTextBlock(ExportBlock.TextBlock block, String sectionTitle) {
      String variant = block.variant() != null ? block.variant() : "paragraph";
      boolean isBullets = "bullets".equals(variant);
      boolean isCallout = "callout".equals(variant);
      double fontSizePt = isCallout ? 12.5 : 12.0;
      List<String> items = isBullets && block.items() != null
          ? block.items()
          : List.of(block.text() != null ? block.text() : "");

      List<TextParagraphSpec> pars = new ArrayList<>(items.size());
      for (int i = 0; i < items.size(); i++) {
        Double sp = i < items.size() - 1 ? 5.0 : null;
        pars.add(new TextParagraphSpec(items.get(i), isBullets, false, false, fontSizePt, theme.text(), "left", sp));
      }

      int textWidth = isCallout ? contentWidth - (int) Math.round(0.28 * EMU_PER_INCH) : contentWidth;
      int totalLines = 0;
      for (String line : items) {
        totalLines += estimateWrappedLines(line, fontSizePt, textWidth);
      }
      int extraSpacing = Math.max(0, items.size() - 1) * 5 + (isCallout ? 22 : 12);
      int h = Math.max(
          (int) Math.round(0.45 * EMU_PER_INCH),
          (int) Math.round((totalLines * fontSizePt * 1.45 + extraSpacing) * EMU_PER_PT)
      );

      SlideDraft slide = ensureSpace(h, sectionTitle);
      String toneColor = "positive".equals(block.tone())
          ? theme.positive()
          : "negative".equals(block.tone())
              ? theme.negative()
              : "warning".equals(block.tone()) ? theme.warning() : theme.accent();

      slide.shapes.add(PptxShapes.buildTextBoxXml(
          allocId(), "Text (" + variant + ")",
          new SlideRect(MARGIN_X, cursorY, contentWidth, h),
          theme.fontFamily(), pars,
          isCallout ? theme.surface() : null,
          isCallout ? toneColor : null,
          isCallout ? 1.5 : 0.0,
          isCallout,
          isCallout ? new PaddingEmu(130000, 90000, 130000, 90000) : new PaddingEmu(0, 20000, 0, 20000),
          "t"
      ));
      slide.hasBodyContent = true;
      cursorY += h + BLOCK_GAP;
    }

    private void addTableBlock(ExportBlock.TableBlock block, String sectionTitle) {
      int captionH = block.caption() != null && !block.caption().isEmpty() ? (int) Math.round(0.32 * EMU_PER_INCH) : 0;
      SlideDraft slide = ensureSpace(captionH + TABLE_ROW_EMU * 2, sectionTitle);
      List<Map<String, Object>> remaining = new ArrayList<>(block.rows());
      boolean firstChunk = true;

      while (!remaining.isEmpty() || (firstChunk && (remaining.isEmpty() || block.totalsRow() != null))) {
        if (firstChunk && captionH > 0) {
          slide.shapes.add(PptxShapes.buildTextBoxXml(
              allocId(), "Table Caption", new SlideRect(MARGIN_X, cursorY, contentWidth, captionH),
              theme.fontFamily(),
              List.of(TextParagraphSpec.of(block.caption(), 11.5, true, theme.mutedText(), "left")),
              null, null, 0.0, false, new PaddingEmu(0, 15000, 0, 15000), "t"
          ));
          cursorY += captionH;
        }

        boolean includeHeader = firstChunk || repeatHeaders;
        int availH = Math.max(TABLE_ROW_EMU * 2, CONTENT_BOTTOM - cursorY);
        int maxSlots = Math.max(2, availH / TABLE_ROW_EMU);
        int dataCapacity = Math.max(1, maxSlots - (includeHeader ? 1 : 0));

        List<Map<String, Object>> slice;
        boolean includeTotals = false;
        if (remaining.isEmpty()) {
          slice = List.of();
          includeTotals = block.totalsRow() != null;
        } else if (remaining.size() <= dataCapacity) {
          if (block.totalsRow() != null && remaining.size() == dataCapacity && dataCapacity > 1) {
            slice = new ArrayList<>(remaining.subList(0, dataCapacity - 1));
            remaining = new ArrayList<>(remaining.subList(dataCapacity - 1, remaining.size()));
          } else {
            slice = new ArrayList<>(remaining);
            remaining.clear();
            includeTotals = block.totalsRow() != null && slice.size() + 1 <= dataCapacity;
          }
        } else {
          slice = new ArrayList<>(remaining.subList(0, dataCapacity));
          remaining = new ArrayList<>(remaining.subList(dataCapacity, remaining.size()));
        }

        int rowCount = (includeHeader ? 1 : 0) + slice.size() + (includeTotals ? 1 : 0);
        int tableH = rowCount * TABLE_ROW_EMU;
        slide.shapes.add(PptxShapes.buildTableXml(
            allocId(),
            block.caption() != null ? block.caption() : "Data Table",
            block, slice, includeHeader, includeTotals,
            new SlideRect(MARGIN_X, cursorY, contentWidth, tableH),
            TABLE_ROW_EMU, theme, locale
        ));
        slide.hasBodyContent = true;
        cursorY += tableH + BLOCK_GAP;
        firstChunk = false;

        boolean needsTotalsCont = block.totalsRow() != null && !includeTotals;
        if (remaining.isEmpty() && !needsTotalsCont) break;

        String contTitle = sectionTitle != null && !sectionTitle.isEmpty() ? sectionTitle + " (cont.)" : null;
        slide = createSlide(false, contTitle, null, null);
      }
    }

    private boolean addVisualMedia(
        byte[] bytes, String dataUrl, String mimeType, Integer widthPx, Integer heightPx,
        String fit, String alt, String caption, String sectionTitle, boolean fullSlide
    ) {
      byte[] mediaBytes = bytes;
      String mediaMime = mimeType;
      if ((mediaBytes == null || mediaBytes.length == 0) && dataUrl != null) {
        var parsed = ExportMediaSupport.parseImageDataUrl(dataUrl);
        if (parsed != null) {
          mediaBytes = parsed.bytes();
          mediaMime = parsed.mimeType();
        }
      }
      if (mediaBytes == null || mediaBytes.length == 0) return false;

      MediaEntry entry = registerMedia(mediaBytes, mediaMime != null ? mediaMime : "image/png");
      boolean hasCaption = caption != null && !caption.isEmpty();
      int captionH = hasCaption ? (int) Math.round(0.3 * EMU_PER_INCH) : 0;
      int remaining = CONTENT_BOTTOM - cursorY - captionH;
      int minImageH = (int) Math.round(2.1 * EMU_PER_INCH);

      SlideDraft slide = slides.get(slides.size() - 1);
      if (remaining < minImageH && slide.hasBodyContent) {
        String contTitle = sectionTitle != null && !sectionTitle.isEmpty() ? sectionTitle + " (cont.)" : null;
        slide = createSlide(false, contTitle, null, null);
      }

      int pad = (int) Math.round(0.15 * EMU_PER_INCH);
      SlideRect targetBounds = (fullSlide && !slide.hasBodyContent && !hasCaption)
          ? new SlideRect(pad, pad, slideWidth - pad * 2, SLIDE_HEIGHT_EMU - pad * 2)
          : new SlideRect(MARGIN_X, cursorY, contentWidth, Math.min(
              (int) Math.round(3.8 * EMU_PER_INCH), Math.max(minImageH, CONTENT_BOTTOM - cursorY - captionH)
          ));

      SlideRect fitted = PptxShapes.fitImageBox(
          targetBounds,
          widthPx != null ? widthPx : entry.naturalWidth(),
          heightPx != null ? heightPx : entry.naturalHeight(),
          fit != null ? fit : "contain"
      );

      String rId = "rId" + (slide.imageRels.size() + 2);
      slide.imageRels.add(new ImageRel(rId, entry.fileName()));
      slide.shapes.add(PptxShapes.buildPictureXml(allocId(), alt, alt, rId, fitted));

      cursorY = fitted.y() + fitted.h();
      if (hasCaption) {
        slide.shapes.add(PptxShapes.buildTextBoxXml(
            allocId(), "Media Caption", new SlideRect(MARGIN_X, cursorY + 30000, contentWidth, captionH),
            theme.fontFamily(),
            List.of(new TextParagraphSpec(caption, false, false, true, 10.0, theme.mutedText(), "center", null)),
            null, null, 0.0, false, new PaddingEmu(0, 10000, 0, 10000), "t"
        ));
        cursorY += captionH + 30000;
      }
      slide.hasBodyContent = true;
      cursorY += BLOCK_GAP;
      return true;
    }

    private void addImageBlock(ExportBlock.ImageBlock block, String sectionTitle, boolean fullSlide) {
      if (addVisualMedia(
          block.bytes(), block.dataUrl(), block.mimeType(), block.widthPx(), block.heightPx(),
          block.fit(), block.alt(), block.caption(), sectionTitle, fullSlide
      )) {
        return;
      }
      int h = (int) Math.round(1.4 * EMU_PER_INCH);
      SlideDraft slide = ensureSpace(h, sectionTitle);
      slide.shapes.add(PptxShapes.buildTextBoxXml(
          allocId(), "External Image Reference", new SlideRect(MARGIN_X, cursorY, contentWidth, h),
          theme.fontFamily(),
          List.of(
              new TextParagraphSpec("Image: " + block.alt(), false, true, false, 12.0, theme.text(), "center", 4.0),
              new TextParagraphSpec(
                  block.caption() != null ? block.caption() : (block.dataUrl() != null ? block.dataUrl() : ""),
                  false, false, false, 10.0, theme.mutedText(), "center", null
              )
          ),
          theme.surface(), theme.border(), 1.0, true, null, "ctr"
      ));
      slide.hasBodyContent = true;
      cursorY += h + BLOCK_GAP;
    }

    private void addSvgBlock(ExportBlock.SvgBlock block, String sectionTitle) {
      if (block.pngFallbackDataUrl() != null && addVisualMedia(
          null, block.pngFallbackDataUrl(), "image/png", block.widthPx(), block.heightPx(),
          "contain", block.alt(), block.caption(), sectionTitle, false
      )) {
        return;
      }
      int h = (int) Math.round(1.6 * EMU_PER_INCH);
      SlideDraft slide = ensureSpace(h, sectionTitle);
      slide.shapes.add(PptxShapes.buildSvgPlaceholderXml(
          block, new SlideRect(MARGIN_X, cursorY, contentWidth, h), theme, this::allocId
      ));
      slide.hasBodyContent = true;
      cursorY += h + BLOCK_GAP;
    }

    private void processBlock(ExportBlock block, String sectionTitle, boolean soloImage) {
      if (block instanceof ExportBlock.HeadingBlock h) {
        addHeadingBlock(h, sectionTitle);
      } else if (block instanceof ExportBlock.TextBlock t) {
        addTextBlock(t, sectionTitle);
      } else if (block instanceof ExportBlock.KpiRowBlock k) {
        int h = (int) Math.round(1.18 * EMU_PER_INCH);
        SlideDraft slide = ensureSpace(h, sectionTitle);
        slide.shapes.addAll(PptxShapes.buildKpiRowXml(k, new SlideRect(MARGIN_X, cursorY, contentWidth, h), theme, this::allocId));
        slide.hasBodyContent = true;
        cursorY += h + BLOCK_GAP;
      } else if (block instanceof ExportBlock.TableBlock tbl) {
        addTableBlock(tbl, sectionTitle);
      } else if (block instanceof ExportBlock.ImageBlock img) {
        addImageBlock(img, sectionTitle, soloImage);
      } else if (block instanceof ExportBlock.SvgBlock svg) {
        addSvgBlock(svg, sectionTitle);
      } else if (block instanceof ExportBlock.PageBreakBlock || block instanceof ExportBlock.SlideBreakBlock) {
        String contTitle = sectionTitle != null && !sectionTitle.isEmpty() ? sectionTitle + " (cont.)" : null;
        createSlide(false, contTitle, null, null);
      } else if (block instanceof ExportBlock.SpeakerNotesBlock notes) {
        if (includeNotes && notes.text() != null && !notes.text().isBlank()) {
          slides.get(slides.size() - 1).notesParts.add(notes.text());
        }
      }
    }

    byte[] build() {
      String author = opts.author() != null ? opts.author() : (doc.author() != null ? doc.author() : "Pallattu Export");
      String createdAt = doc.createdAt() != null ? doc.createdAt() : Instant.now().toString();

      if (opts.includeCoverSlide()) {
        addCoverSlide(author);
      }

      for (ExportSection section : doc.sections()) {
        createSlide(false, section.title(), section.subtitle(), section.speakerNotes());
        var bodyBlocks = section.blocks().stream().filter(b -> !(b instanceof ExportBlock.SpeakerNotesBlock)).toList();
        boolean isSoloImage = (section.title() == null || section.title().isEmpty())
            && (section.subtitle() == null || section.subtitle().isEmpty())
            && bodyBlocks.size() == 1
            && bodyBlocks.get(0) instanceof ExportBlock.ImageBlock img
            && (img.caption() == null || img.caption().isEmpty());
        for (ExportBlock block : section.blocks()) {
          processBlock(block, section.title(), isSoloImage);
        }
      }

      int slideCount = slides.size();
      String footerText = doc.page() != null ? doc.page().footerText() : null;
      boolean showNumbers = doc.page() != null && Boolean.TRUE.equals(doc.page().showPageNumbers());
      if ((footerText != null && !footerText.isEmpty()) || showNumbers) {
        int leftW = (int) Math.round(contentWidth * 0.72);
        int rightW = contentWidth - leftW;
        for (int i = 0; i < slides.size(); i++) {
          SlideDraft slide = slides.get(i);
          if (slide.isCover) continue;
          if (footerText != null && !footerText.isEmpty()) {
            slide.shapes.add(PptxShapes.buildTextBoxXml(
                allocId(), "Slide Footer",
                new SlideRect(MARGIN_X, FOOTER_Y, leftW, (int) Math.round(0.32 * EMU_PER_INCH)),
                theme.fontFamily(),
                List.of(TextParagraphSpec.of(footerText, 9.0, false, theme.mutedText(), "left")),
                null, null, 0.0, false, new PaddingEmu(0, 0, 0, 0), "t"
            ));
          }
          if (showNumbers) {
            slide.shapes.add(PptxShapes.buildTextBoxXml(
                allocId(), "Slide Number",
                new SlideRect(MARGIN_X + leftW, FOOTER_Y, rightW, (int) Math.round(0.32 * EMU_PER_INCH)),
                theme.fontFamily(),
                List.of(TextParagraphSpec.of((i + 1) + " / " + slideCount, 9.0, false, theme.mutedText(), "right")),
                null, null, 0.0, false, new PaddingEmu(0, 0, 0, 0), "t"
            ));
          }
        }
      }

      return PptxPackageXml.assemblePackage(
          doc.title(), author, createdAt, theme, slideWidth, SLIDE_HEIGHT_EMU, slideSizeType, slides, mediaEntries
      );
    }
  }
}
