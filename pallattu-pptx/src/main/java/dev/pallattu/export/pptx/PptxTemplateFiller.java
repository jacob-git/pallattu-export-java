package dev.pallattu.export.pptx;

import static dev.pallattu.export.pptx.PptxShapes.EMU_PER_INCH;
import static dev.pallattu.export.pptx.PptxTemplateXml.IMAGE_REL_TYPE;
import static dev.pallattu.export.pptx.PptxTemplateXml.LAYOUT_REL_TYPE;
import static dev.pallattu.export.pptx.PptxTemplateXml.NOTES_REL_TYPE;
import static dev.pallattu.export.pptx.XmlSupport.decodeXmlEntities;
import static dev.pallattu.export.pptx.XmlSupport.escapeXml;

import dev.pallattu.export.core.ExportArtifact;
import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportMediaSupport;
import dev.pallattu.export.core.ExportResolvedTheme;
import dev.pallattu.export.core.ExportSection;
import dev.pallattu.export.core.ExportTheme;
import dev.pallattu.export.core.ExportValueFormatter;
import dev.pallattu.export.pptx.PptxShapes.PaddingEmu;
import dev.pallattu.export.pptx.PptxShapes.SlideRect;
import dev.pallattu.export.pptx.PptxShapes.TextParagraphSpec;
import dev.pallattu.export.pptx.PptxTemplateXml.ParsedPresentationSlide;
import dev.pallattu.export.pptx.PptxTemplateXml.ParsedRelationship;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PptxTemplateFiller {
  public record TablePatch(Integer slide, Integer tableIndex, String matchToken, List<String> headers, List<List<Object>> rows) {}

  public record ImagePatch(Integer slide, Integer imageIndex, String altMatch, String dataUrl, byte[] bytes, String mimeType, String alt) {}

  public record RepeatItem(Map<String, Object> values, List<TablePatch> tables, List<ImagePatch> images) {}

  public record RepeatSlide(int slide, List<RepeatItem> items) {}

  public record AppendSlide(ExportSection section, Integer layoutIndex, Integer insertAt) {}

  public record FillOptions(
      Map<String, Object> values,
      List<TablePatch> tables,
      List<ImagePatch> images,
      List<RepeatSlide> repeatSlides,
      List<Integer> removeSlides,
      List<AppendSlide> appendSlides,
      String missingPlaceholder,
      Function<Object, String> formatValue,
      String title,
      String author,
      String fileName,
      ExportTheme theme
  ) {
    public static FillOptions empty() {
      return new FillOptions(null, null, null, null, null, null, "empty", null, null, null, null, null);
    }
  }

  public record SlideInfo(int slideNumber, List<String> placeholders, int tableCount, List<String> imageAlts) {}

  public record TemplateInfo(int slideCount, int slideWidthEmu, int slideHeightEmu, int layoutCount, List<String> placeholders, List<SlideInfo> slides) {}

  private static final Pattern PIC_RE = Pattern.compile("<p:pic\\b[^>]*>([\\s\\S]*?)</p:pic>");
  private static final Pattern SLIDE_NUM_RE = Pattern.compile("^ppt/slides/slide(\\d+)\\.xml$", Pattern.CASE_INSENSITIVE);
  private static final Pattern LAYOUT_NUM_RE = Pattern.compile("^ppt/slideLayouts/slideLayout\\d+\\.xml$", Pattern.CASE_INSENSITIVE);
  private static final Pattern MEDIA_NUM_RE = Pattern.compile("^ppt/media/\\D*(\\d+)\\.", Pattern.CASE_INSENSITIVE);

  private PptxTemplateFiller() {}

  public static TemplateInfo inspect(byte[] pptxBytes) {
    Map<String, byte[]> entries = PptxZipSupport.readZip(pptxBytes);
    byte[] presBytes = entries.get("ppt/presentation.xml");
    byte[] presRelsBytes = entries.get("ppt/_rels/presentation.xml.rels");
    if (presBytes == null || presRelsBytes == null) {
      throw new IllegalArgumentException("PPTX template is missing ppt/presentation.xml or relationships.");
    }
    var meta = PptxTemplateXml.readPresentationMeta(
        new String(presBytes, StandardCharsets.UTF_8),
        new String(presRelsBytes, StandardCharsets.UTF_8)
    );
    int layoutCount = (int) entries.keySet().stream().filter(k -> LAYOUT_NUM_RE.matcher(k).matches()).count();

    Set<String> allPlaceholders = new LinkedHashSet<>();
    List<SlideInfo> slideInfos = new ArrayList<>();
    for (int i = 0; i < meta.slides().size(); i++) {
      byte[] sBytes = entries.get(meta.slides().get(i).partName());
      String xml = sBytes != null ? new String(sBytes, StandardCharsets.UTF_8) : "";
      List<String> phs = PptxTemplateXml.collectPlaceholdersInXml(xml);
      allPlaceholders.addAll(phs);
      int tables = xml.split("<a:tbl>", -1).length - 1;
      List<String> alts = collectPicAlts(xml);
      slideInfos.add(new SlideInfo(i + 1, phs, tables, alts));
    }

    return new TemplateInfo(
        meta.slides().size(), meta.slideWidthEmu(), meta.slideHeightEmu(), layoutCount,
        List.copyOf(allPlaceholders), List.copyOf(slideInfos)
    );
  }

  private static List<String> collectPicAlts(String slideXml) {
    List<String> alts = new ArrayList<>();
    Matcher m = PIC_RE.matcher(slideXml);
    while (m.find()) {
      String inner = m.group(1);
      Matcher cNv = Pattern.compile("<p:cNvPr\\b([^>]*)/>", Pattern.CASE_INSENSITIVE).matcher(inner);
      if (cNv.find()) {
        String attrs = cNv.group(1);
        String descr = readAttr(attrs, "descr");
        String name = readAttr(attrs, "name");
        alts.add(decodeXmlEntities(descr != null ? descr : (name != null ? name : "")));
      }
    }
    return alts;
  }

  private static String readAttr(String attrs, String name) {
    Matcher m = Pattern.compile("\\b" + Pattern.quote(name) + "=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE).matcher(attrs);
    return m.find() ? m.group(1) : null;
  }

  private static int maxNumberInPattern(Iterable<String> keys, Pattern re) {
    int max = 0;
    for (String k : keys) {
      Matcher m = re.matcher(k);
      if (m.find()) {
        int val = Integer.parseInt(m.group(1));
        if (val > max) max = val;
      }
    }
    return max;
  }

  public static ExportArtifact fill(byte[] pptxBytes, FillOptions options) {
    FillOptions opts = options != null ? options : FillOptions.empty();
    Map<String, byte[]> entries = PptxZipSupport.readZip(pptxBytes);
    byte[] presBytes = entries.get("ppt/presentation.xml");
    byte[] presRelsBytes = entries.get("ppt/_rels/presentation.xml.rels");
    if (presBytes == null || presRelsBytes == null) {
      throw new IllegalArgumentException("PPTX template is missing ppt/presentation.xml or relationships.");
    }

    String presXml = new String(presBytes, StandardCharsets.UTF_8);
    String presRelsXml = new String(presRelsBytes, StandardCharsets.UTF_8);
    var meta = PptxTemplateXml.readPresentationMeta(presXml, presRelsXml);
    var presRels = PptxTemplateXml.parseRelationshipsXml(presRelsXml);

    int nextSlideNum = maxNumberInPattern(entries.keySet(), SLIDE_NUM_RE) + 1;
    int maxSlideId = meta.slides().stream().mapToInt(ParsedPresentationSlide::id).max().orElse(255);
    AtomicInteger nextSlideId = new AtomicInteger(Math.max(255, maxSlideId) + 1);
    int maxRId = presRels.stream()
        .mapToInt(r -> r.id().toLowerCase().startsWith("rid") ? safeParseInt(r.id().substring(3)) : 0)
        .max().orElse(0);
    AtomicInteger nextRIdNum = new AtomicInteger(maxRId + 1);
    AtomicInteger nextMediaNum = new AtomicInteger(maxNumberInPattern(entries.keySet(), MEDIA_NUM_RE) + 1);
    boolean[] mediaFlags = {
        entries.keySet().stream().anyMatch(k -> k.toLowerCase().endsWith(".png")),
        entries.keySet().stream().anyMatch(k -> k.toLowerCase().endsWith(".jpg") || k.toLowerCase().endsWith(".jpeg"))
    };

    Set<Integer> removeSet = new HashSet<>(opts.removeSlides() != null ? opts.removeSlides() : List.of());
    Map<Integer, RepeatSlide> repeatBySlide = new HashMap<>();
    if (opts.repeatSlides() != null) {
      for (RepeatSlide rs : opts.repeatSlides()) repeatBySlide.put(rs.slide(), rs);
    }

    String defaultLayoutTarget = "../slideLayouts/slideLayout1.xml";
    if (!meta.slides().isEmpty()) {
      byte[] firstRelsBytes = entries.get(PptxTemplateXml.getSlideRelsPath(meta.slides().get(0).partName()));
      if (firstRelsBytes != null) {
        for (var r : PptxTemplateXml.parseRelationshipsXml(new String(firstRelsBytes, StandardCharsets.UTF_8))) {
          if (LAYOUT_REL_TYPE.equals(r.type())) {
            defaultLayoutTarget = r.target();
            break;
          }
        }
      }
    }

    Map<String, Object> globalValues = opts.values() != null ? opts.values() : Map.of();
    String missingPolicy = opts.missingPlaceholder() != null ? opts.missingPlaceholder() : "empty";
    List<ParsedPresentationSlide> finalSlides = new ArrayList<>();
    List<String> removedParts = new ArrayList<>();

    for (int idx = 0; idx < meta.slides().size(); idx++) {
      int slideNum = idx + 1;
      ParsedPresentationSlide orig = meta.slides().get(idx);
      String relsPath = PptxTemplateXml.getSlideRelsPath(orig.partName());

      if (removeSet.contains(slideNum)) {
        entries.remove(orig.partName());
        entries.remove(relsPath);
        removedParts.add(orig.partName());
        continue;
      }

      byte[] origBytes = entries.get(orig.partName());
      if (origBytes == null) continue;
      String origXml = new String(origBytes, StandardCharsets.UTF_8);
      List<ParsedRelationship> origRels = entries.containsKey(relsPath)
          ? PptxTemplateXml.parseRelationshipsXml(new String(entries.get(relsPath), StandardCharsets.UTF_8))
          : List.of();

      List<TablePatch> slideTables = filterTables(opts.tables(), slideNum);
      List<ImagePatch> slideImages = filterImages(opts.images(), slideNum);
      RepeatSlide repeatCfg = repeatBySlide.get(slideNum);

      if (repeatCfg != null) {
        if (repeatCfg.items() == null || repeatCfg.items().isEmpty()) {
          entries.remove(orig.partName());
          entries.remove(relsPath);
          removedParts.add(orig.partName());
          continue;
        }
        for (int itemIdx = 0; itemIdx < repeatCfg.items().size(); itemIdx++) {
          RepeatItem item = repeatCfg.items().get(itemIdx);
          Map<String, Object> scope = new HashMap<>(globalValues);
          if (item.values() != null) scope.putAll(item.values());
          scope.put("$index", itemIdx);
          scope.put("$number", itemIdx + 1);

          List<TablePatch> mergedTables = new ArrayList<>(slideTables);
          if (item.tables() != null) mergedTables.addAll(item.tables());
          List<ImagePatch> mergedImages = new ArrayList<>(slideImages);
          if (item.images() != null) mergedImages.addAll(item.images());

          if (itemIdx == 0) {
            List<ParsedRelationship> itemRels = new ArrayList<>(origRels);
            String patched = applyPatches(origXml, itemRels, entries, scope, missingPolicy, opts.formatValue(), mergedTables, mergedImages, nextMediaNum, mediaFlags);
            entries.put(orig.partName(), patched.getBytes(StandardCharsets.UTF_8));
            if (!itemRels.isEmpty()) entries.put(relsPath, PptxTemplateXml.serializeRelationshipsXml(itemRels).getBytes(StandardCharsets.UTF_8));
            finalSlides.add(orig);
          } else {
            String newPart = "ppt/slides/slide" + (nextSlideNum++) + ".xml";
            String newRelsPath = PptxTemplateXml.getSlideRelsPath(newPart);
            // Strip notesSlide links on cloned slides to avoid PowerPoint duplicate-notes warnings.
            List<ParsedRelationship> clonedRels = origRels.stream().filter(r -> !NOTES_REL_TYPE.equals(r.type())).collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
            String patched = applyPatches(origXml, clonedRels, entries, scope, missingPolicy, opts.formatValue(), mergedTables, mergedImages, nextMediaNum, mediaFlags);
            entries.put(newPart, patched.getBytes(StandardCharsets.UTF_8));
            if (!clonedRels.isEmpty()) entries.put(newRelsPath, PptxTemplateXml.serializeRelationshipsXml(clonedRels).getBytes(StandardCharsets.UTF_8));
            finalSlides.add(new ParsedPresentationSlide(nextSlideId.getAndIncrement(), "rId" + nextRIdNum.getAndIncrement(), newPart));
          }
        }
        continue;
      }

      List<ParsedRelationship> slideRels = new ArrayList<>(origRels);
      String updated = applyPatches(origXml, slideRels, entries, globalValues, missingPolicy, opts.formatValue(), slideTables, slideImages, nextMediaNum, mediaFlags);
      entries.put(orig.partName(), updated.getBytes(StandardCharsets.UTF_8));
      if (!slideRels.isEmpty()) entries.put(relsPath, PptxTemplateXml.serializeRelationshipsXml(slideRels).getBytes(StandardCharsets.UTF_8));
      finalSlides.add(orig);
    }

    if (opts.appendSlides() != null) {
      for (AppendSlide appendSpec : opts.appendSlides()) {
        String newPart = "ppt/slides/slide" + (nextSlideNum++) + ".xml";
        String newRelsPath = PptxTemplateXml.getSlideRelsPath(newPart);
        String layoutTarget = defaultLayoutTarget;
        if (appendSpec.layoutIndex() != null && appendSpec.layoutIndex() >= 1) {
          String candidate = "ppt/slideLayouts/slideLayout" + appendSpec.layoutIndex() + ".xml";
          if (entries.containsKey(candidate)) layoutTarget = "../slideLayouts/slideLayout" + appendSpec.layoutIndex() + ".xml";
        }
        List<ParsedRelationship> builtRels = new ArrayList<>();
        String builtXml = buildBrandedSlide(appendSpec.section(), meta.slideWidthEmu(), meta.slideHeightEmu(), layoutTarget, opts.theme(), builtRels, entries, nextMediaNum, mediaFlags);
        entries.put(newPart, builtXml.getBytes(StandardCharsets.UTF_8));
        entries.put(newRelsPath, PptxTemplateXml.serializeRelationshipsXml(builtRels).getBytes(StandardCharsets.UTF_8));

        var added = new ParsedPresentationSlide(nextSlideId.getAndIncrement(), "rId" + nextRIdNum.getAndIncrement(), newPart);
        if (appendSpec.insertAt() != null) {
          int insertIdx = Math.max(0, Math.min(finalSlides.size(), appendSpec.insertAt() - 1));
          finalSlides.add(insertIdx, added);
        } else {
          finalSlides.add(added);
        }
      }
    }

    PptxTemplateXml.updatePresentationManifests(entries, presXml, presRelsXml, finalSlides);
    byte[] ctBytes = entries.get("[Content_Types].xml");
    if (ctBytes != null) {
      String ctXml = PptxTemplateXml.updateContentTypesXml(
          new String(ctBytes, StandardCharsets.UTF_8),
          finalSlides.stream().map(ParsedPresentationSlide::partName).toList(),
          removedParts, mediaFlags[0], mediaFlags[1]
      );
      entries.put("[Content_Types].xml", ctXml.getBytes(StandardCharsets.UTF_8));
    }
    PptxTemplateXml.updateAppAndCoreProps(entries, finalSlides.size(), opts.title(), opts.author());

    byte[] outBytes = PptxZipSupport.writeZip(entries);
    String fileName = ExportValueFormatter.defaultFileName(opts.title() != null ? opts.title() : "presentation-filled", "pptx", opts.fileName());
    return new ExportArtifact("pptx", PptxExporter.PPTX_MIME, fileName, outBytes, finalSlides.size());
  }

  private static List<TablePatch> filterTables(List<TablePatch> all, int slideNum) {
    if (all == null) return List.of();
    return all.stream().filter(t -> t.slide() == null || t.slide() == slideNum).toList();
  }

  private static List<ImagePatch> filterImages(List<ImagePatch> all, int slideNum) {
    if (all == null) return List.of();
    return all.stream().filter(img -> img.slide() == null || img.slide() == slideNum).toList();
  }

  private static String applyPatches(
      String xml,
      List<ParsedRelationship> rels,
      Map<String, byte[]> entries,
      Map<String, Object> scope,
      String missingPolicy,
      Function<Object, String> formatter,
      List<TablePatch> tablePatches,
      List<ImagePatch> imagePatches,
      AtomicInteger nextMediaNum,
      boolean[] mediaFlags
  ) {
    String out = PptxTemplateXml.replaceTokensInXml(xml, scope, missingPolicy, formatter);
    out = PptxTemplateXml.patchSlideTablesXml(out, tablePatches);
    return patchImages(out, rels, entries, imagePatches, nextMediaNum, mediaFlags);
  }

  private static String patchImages(
      String slideXml,
      List<ParsedRelationship> rels,
      Map<String, byte[]> entries,
      List<ImagePatch> patches,
      AtomicInteger nextMediaNum,
      boolean[] mediaFlags
  ) {
    if (patches == null || patches.isEmpty() || !slideXml.contains("<p:pic")) return slideXml;
    Matcher m = PIC_RE.matcher(slideXml);
    StringBuilder out = new StringBuilder(slideXml.length());
    int picIdx = 0;

    while (m.find()) {
      String picXml = m.group();
      int idx = picIdx++;
      Matcher cNv = Pattern.compile("<p:cNvPr\\b([^>]*)/>", Pattern.CASE_INSENSITIVE).matcher(picXml);
      String attrs = cNv.find() ? cNv.group(1) : "";
      String descr = decodeXmlEntities(readAttr(attrs, "descr"));
      String name = decodeXmlEntities(readAttr(attrs, "name"));
      Matcher blip = Pattern.compile("<a:blip\\b[^>]*\\br:embed=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE).matcher(picXml);
      if (!blip.find()) {
        m.appendReplacement(out, Matcher.quoteReplacement(picXml));
        continue;
      }
      String embedId = blip.group(1);

      ImagePatch match = null;
      for (ImagePatch p : patches) {
        if ((p.altMatch() != null && (descr.contains(p.altMatch()) || name.contains(p.altMatch())))
            || (p.imageIndex() != null && p.imageIndex() == idx)
            || (p.altMatch() == null && p.imageIndex() == null && idx == 0)) {
          match = p;
          break;
        }
      }
      if (match == null) {
        m.appendReplacement(out, Matcher.quoteReplacement(picXml));
        continue;
      }

      byte[] imgBytes = match.bytes();
      String mime = match.mimeType();
      if ((imgBytes == null || imgBytes.length == 0) && match.dataUrl() != null) {
        var parsed = ExportMediaSupport.parseImageDataUrl(match.dataUrl());
        if (parsed != null) {
          imgBytes = parsed.bytes();
          mime = parsed.mimeType();
        }
      }
      if (imgBytes == null || imgBytes.length == 0) {
        m.appendReplacement(out, Matcher.quoteReplacement(picXml));
        continue;
      }
      String resolvedMime = mime != null ? mime : "image/png";
      if ("image/png".equals(resolvedMime)) mediaFlags[0] = true;
      else mediaFlags[1] = true;

      String ext = "image/png".equals(resolvedMime) ? "png" : "jpeg";
      String mediaFile = "tpl_img_" + nextMediaNum.getAndIncrement() + "." + ext;
      entries.put("ppt/media/" + mediaFile, imgBytes);
      updateOrAddRel(rels, embedId, "../media/" + mediaFile);

      String nextPic = picXml;
      if (match.alt() != null) {
        String escAlt = escapeXml(match.alt());
        nextPic = nextPic.contains("descr=\"")
            ? nextPic.replaceAll("(?i)\\bdescr=\"[^\"]*\"", Matcher.quoteReplacement("descr=\"" + escAlt + "\""))
            : nextPic.replaceFirst("(?i)<p:cNvPr\\b", Matcher.quoteReplacement("<p:cNvPr descr=\"" + escAlt + "\""));
      }
      m.appendReplacement(out, Matcher.quoteReplacement(nextPic));
    }
    m.appendTail(out);
    return out.toString();
  }

  private static void updateOrAddRel(List<ParsedRelationship> rels, String id, String target) {
    for (int i = 0; i < rels.size(); i++) {
      if (id.equals(rels.get(i).id())) {
        rels.set(i, new ParsedRelationship(id, IMAGE_REL_TYPE, target));
        return;
      }
    }
    rels.add(new ParsedRelationship(id, IMAGE_REL_TYPE, target));
  }

  private static String buildBrandedSlide(
      ExportSection sec,
      int slideWidth,
      int slideHeight,
      String layoutTarget,
      ExportTheme rawTheme,
      List<ParsedRelationship> rels,
      Map<String, byte[]> entries,
      AtomicInteger nextMediaNum,
      boolean[] mediaFlags
  ) {
    rels.add(new ParsedRelationship("rId1", LAYOUT_REL_TYPE, layoutTarget));
    ExportResolvedTheme theme = ExportResolvedTheme.resolve(rawTheme);
    int marginX = (int) Math.round(0.6 * EMU_PER_INCH);
    int marginTop = (int) Math.round(0.5 * EMU_PER_INCH);
    int contentW = Math.max(EMU_PER_INCH * 4, slideWidth - marginX * 2);
    int maxBottom = slideHeight - (int) Math.round(0.45 * EMU_PER_INCH);
    int cursorY = marginTop;
    AtomicInteger shapeId = new AtomicInteger(2);
    List<String> shapes = new ArrayList<>();

    if (sec.title() != null && !sec.title().isEmpty()) {
      int h = (int) Math.round(0.55 * EMU_PER_INCH);
      shapes.add(PptxShapes.buildTextBoxXml(
          shapeId.getAndIncrement(), "Section Title", new SlideRect(marginX, cursorY, contentW, h),
          theme.fontFamily(), List.of(TextParagraphSpec.of(sec.title(), 22.0, true, theme.text(), "left")),
          null, null, 0.0, false, new PaddingEmu(0, 20000, 0, 10000), "t"
      ));
      cursorY += h + (int) Math.round(0.08 * EMU_PER_INCH);
    }

    for (ExportBlock blk : sec.blocks()) {
      if (cursorY >= maxBottom) break;
      if (blk instanceof ExportBlock.HeadingBlock hb) {
        double sz = hb.level() == 1 ? 20.0 : (hb.level() == 2 ? 16.0 : 13.0);
        int h = (int) Math.round((sz / 72.0 + 0.16) * EMU_PER_INCH);
        shapes.add(PptxShapes.buildTextBoxXml(
            shapeId.getAndIncrement(), "Heading " + hb.level(), new SlideRect(marginX, cursorY, contentW, h),
            theme.fontFamily(), List.of(TextParagraphSpec.of(hb.text(), sz, true, theme.text(), "left")),
            null, null, 0.0, false, new PaddingEmu(0, 15000, 0, 15000), "t"
        ));
        cursorY += h + (int) Math.round(0.12 * EMU_PER_INCH);
      } else if (blk instanceof ExportBlock.TextBlock tb) {
        boolean bullets = "bullets".equals(tb.variant()) && tb.items() != null && !tb.items().isEmpty();
        List<TextParagraphSpec> pars = bullets
            ? tb.items().stream().map(i -> new TextParagraphSpec(i, true, false, false, 12.0, theme.text(), "left", 4.0)).toList()
            : List.of(TextParagraphSpec.of(tb.text() != null ? tb.text() : "", 12.0, false, theme.text(), "left"));
        int h = Math.min(maxBottom - cursorY, (int) Math.round((pars.size() * 0.34 + 0.25) * EMU_PER_INCH));
        shapes.add(PptxShapes.buildTextBoxXml(
            shapeId.getAndIncrement(), "Text Block", new SlideRect(marginX, cursorY, contentW, h),
            theme.fontFamily(), pars,
            "callout".equals(tb.variant()) ? theme.surface() : null,
            "callout".equals(tb.variant()) ? theme.accent() : null,
            "callout".equals(tb.variant()) ? 1.5 : 0.0,
            "callout".equals(tb.variant()), null, "t"
        ));
        cursorY += h + (int) Math.round(0.14 * EMU_PER_INCH);
      } else if (blk instanceof ExportBlock.KpiRowBlock kpi) {
        int h = (int) Math.round(1.15 * EMU_PER_INCH);
        shapes.addAll(PptxShapes.buildKpiRowXml(kpi, new SlideRect(marginX, cursorY, contentW, h), theme, shapeId::getAndIncrement));
        cursorY += h + (int) Math.round(0.15 * EMU_PER_INCH);
      } else if (blk instanceof ExportBlock.TableBlock tbl) {
        int rowH = (int) Math.round(0.34 * EMU_PER_INCH);
        int rows = 1 + tbl.rows().size() + (tbl.totalsRow() != null ? 1 : 0);
        int h = Math.min(maxBottom - cursorY, Math.max(rowH * 2, rows * rowH));
        shapes.add(PptxShapes.buildTableXml(
            shapeId.getAndIncrement(), tbl.caption() != null ? tbl.caption() : "Table",
            tbl, tbl.rows(), true, tbl.totalsRow() != null,
            new SlideRect(marginX, cursorY, contentW, h), rowH, theme, "en-US"
        ));
        cursorY += h + (int) Math.round(0.15 * EMU_PER_INCH);
      } else if (blk instanceof ExportBlock.ImageBlock img) {
        byte[] imgBytes = img.bytes();
        String mime = img.mimeType();
        if ((imgBytes == null || imgBytes.length == 0) && img.dataUrl() != null) {
          var parsed = ExportMediaSupport.parseImageDataUrl(img.dataUrl());
          if (parsed != null) {
            imgBytes = parsed.bytes();
            mime = parsed.mimeType();
          }
        }
        if (imgBytes != null && imgBytes.length > 0) {
          String resolvedMime = mime != null ? mime : "image/png";
          if ("image/png".equals(resolvedMime)) mediaFlags[0] = true;
          else mediaFlags[1] = true;
          String mediaFile = "tpl_img_" + nextMediaNum.getAndIncrement() + "." + ("image/png".equals(resolvedMime) ? "png" : "jpeg");
          entries.put("ppt/media/" + mediaFile, imgBytes);
          String rId = "rId" + (rels.size() + 1);
          rels.add(new ParsedRelationship(rId, IMAGE_REL_TYPE, "../media/" + mediaFile));
          var dims = ExportMediaSupport.readImageDimensions(imgBytes, resolvedMime);
          int boxH = Math.max((int) Math.round(1.5 * EMU_PER_INCH), maxBottom - cursorY);
          SlideRect rect = PptxShapes.fitImageBox(
              new SlideRect(marginX, cursorY, contentW, boxH),
              img.widthPx() != null ? img.widthPx() : (dims != null ? dims.width() : null),
              img.heightPx() != null ? img.heightPx() : (dims != null ? dims.height() : null),
              img.fit() != null ? img.fit() : "contain"
          );
          shapes.add(PptxShapes.buildPictureXml(shapeId.getAndIncrement(), img.alt(), img.alt(), rId, rect));
          cursorY = rect.y() + rect.h() + (int) Math.round(0.15 * EMU_PER_INCH);
        }
      }
    }

    // Omit <p:bg> so the corporate template slideMaster/slideLayout theme applies automatically.
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
          <p:cSld>
            <p:spTree>
              <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
              <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
              %s
            </p:spTree>
          </p:cSld>
          <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
        </p:sld>""".formatted(String.join("\n      ", shapes));
  }

  private static int safeParseInt(String s) {
    try {
      return Integer.parseInt(s);
    } catch (NumberFormatException ex) {
      return 0;
    }
  }
}
