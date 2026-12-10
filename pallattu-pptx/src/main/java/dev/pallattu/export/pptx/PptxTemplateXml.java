package dev.pallattu.export.pptx;

import static dev.pallattu.export.pptx.XmlSupport.decodeXmlEntities;
import static dev.pallattu.export.pptx.XmlSupport.escapeXml;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PptxTemplateXml {
  static final String SLIDE_REL_TYPE =
      "http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide";
  static final String LAYOUT_REL_TYPE =
      "http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout";
  static final String IMAGE_REL_TYPE =
      "http://schemas.openxmlformats.org/officeDocument/2006/relationships/image";
  static final String NOTES_REL_TYPE =
      "http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesSlide";

  record ParsedRelationship(String id, String type, String target) {}

  record ParsedPresentationSlide(int id, String rId, String partName) {}

  record PresentationMeta(List<ParsedPresentationSlide> slides, int slideWidthEmu, int slideHeightEmu) {}

  private record TextRunSpan(
      int xmlStart,
      int xmlEnd,
      String runXml,
      String tFullMatch,
      String tAttrs,
      String text,
      int textStart,
      int textEnd
  ) {}

  private record TokenSpan(int start, int end, String replacement) {}

  private static final Pattern REL_TAG_RE = Pattern.compile("<Relationship\\b([^>]*)/>", Pattern.CASE_INSENSITIVE);
  private static final Pattern SLD_SZ_RE = Pattern.compile("<p:sldSz\\b([^>]*)/>", Pattern.CASE_INSENSITIVE);
  private static final Pattern SLD_ID_LST_RE = Pattern.compile("<p:sldIdLst>([\\s\\S]*?)</p:sldIdLst>", Pattern.CASE_INSENSITIVE);
  private static final Pattern SLD_ID_RE = Pattern.compile("<p:sldId\\b([^>]*)/>", Pattern.CASE_INSENSITIVE);
  private static final Pattern PARA_RE = Pattern.compile("<a:p\\b[^>]*>[\\s\\S]*?</a:p>");
  private static final Pattern RUN_RE = Pattern.compile("<a:r\\b[^>]*>[\\s\\S]*?</a:r>");
  private static final Pattern T_TAG_RE = Pattern.compile("<a:t(\\b[^>]*)?>([\\s\\S]*?)</a:t>");
  private static final Pattern TOKEN_RE = Pattern.compile("\\{\\{\\s*([^{}]+?)\\s*}}");
  private static final Pattern TBL_RE = Pattern.compile("<a:tbl>[\\s\\S]*?</a:tbl>");
  private static final Pattern TR_RE = Pattern.compile("<a:tr\\b[^>]*>[\\s\\S]*?</a:tr>");
  private static final Pattern TC_RE = Pattern.compile("<a:tc\\b[^>]*>[\\s\\S]*?</a:tc>");

  private PptxTemplateXml() {}

  private static String readAttr(String attrs, String name) {
    Matcher m = Pattern.compile("\\b" + Pattern.quote(name) + "=\"([^\"]*)\"", Pattern.CASE_INSENSITIVE).matcher(attrs);
    return m.find() ? m.group(1) : null;
  }

  static String resolveZipTarget(String basePartPath, String target) {
    if (target.startsWith("/")) return target.substring(1);
    List<String> parts = new ArrayList<>();
    String[] baseSegs = basePartPath.split("/");
    for (int i = 0; i < baseSegs.length - 1; i++) {
      if (!baseSegs[i].isEmpty()) parts.add(baseSegs[i]);
    }
    for (String seg : target.split("/")) {
      if (seg.isEmpty() || ".".equals(seg)) continue;
      if ("..".equals(seg)) {
        if (!parts.isEmpty()) parts.remove(parts.size() - 1);
      } else {
        parts.add(seg);
      }
    }
    return String.join("/", parts);
  }

  static String getSlideRelsPath(String slidePartPath) {
    int slash = slidePartPath.lastIndexOf('/');
    String dir = slash >= 0 ? slidePartPath.substring(0, slash) : "";
    String file = slash >= 0 ? slidePartPath.substring(slash + 1) : slidePartPath;
    return dir.isEmpty() ? "_rels/" + file + ".rels" : dir + "/_rels/" + file + ".rels";
  }

  static List<ParsedRelationship> parseRelationshipsXml(String xml) {
    List<ParsedRelationship> list = new ArrayList<>();
    Matcher m = REL_TAG_RE.matcher(xml);
    while (m.find()) {
      String attrs = m.group(1);
      String id = readAttr(attrs, "Id");
      String type = readAttr(attrs, "Type");
      String target = readAttr(attrs, "Target");
      if (id != null && type != null && target != null) {
        list.add(new ParsedRelationship(id, type, target));
      }
    }
    return list;
  }

  static String serializeRelationshipsXml(List<ParsedRelationship> rels) {
    StringBuilder sb = new StringBuilder();
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n");
    sb.append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n");
    for (ParsedRelationship r : rels) {
      sb.append("  <Relationship Id=\"").append(escapeXml(r.id()))
          .append("\" Type=\"").append(escapeXml(r.type()))
          .append("\" Target=\"").append(escapeXml(r.target())).append("\"/>\n");
    }
    sb.append("</Relationships>");
    return sb.toString();
  }

  static PresentationMeta readPresentationMeta(String presXml, String presRelsXml) {
    List<ParsedRelationship> rels = parseRelationshipsXml(presRelsXml);
    int cx = 12192000;
    int cy = 6858000;
    Matcher szM = SLD_SZ_RE.matcher(presXml);
    if (szM.find()) {
      String cxStr = readAttr(szM.group(1), "cx");
      String cyStr = readAttr(szM.group(1), "cy");
      if (cxStr != null) cx = Math.max(1, Integer.parseInt(cxStr));
      if (cyStr != null) cy = Math.max(1, Integer.parseInt(cyStr));
    }

    List<ParsedPresentationSlide> slides = new ArrayList<>();
    Matcher lstM = SLD_ID_LST_RE.matcher(presXml);
    if (lstM.find()) {
      Matcher sldM = SLD_ID_RE.matcher(lstM.group(1));
      while (sldM.find()) {
        String idStr = readAttr(sldM.group(1), "id");
        String rId = readAttr(sldM.group(1), "r:id");
        if (idStr == null || rId == null) continue;
        ParsedRelationship rel = rels.stream().filter(r -> rId.equals(r.id())).findFirst().orElse(null);
        if (rel == null) continue;
        slides.add(new ParsedPresentationSlide(
            Integer.parseInt(idStr),
            rId,
            resolveZipTarget("ppt/presentation.xml", rel.target())
        ));
      }
    }
    return new PresentationMeta(slides, cx, cy);
  }

  static Object resolveDotPath(Map<String, Object> scope, String path) {
    if (scope == null || path == null || path.isBlank()) return null;
    Object cur = scope;
    for (String seg : path.trim().split("\\.")) {
      if (seg.isEmpty() || "class".equals(seg) || "classLoader".equals(seg)) return null;
      if (cur == null) return null;
      if (cur instanceof Map<?, ?> map) {
        cur = map.get(seg);
      } else if (cur instanceof List<?> list) {
        try {
          int idx = Integer.parseInt(seg);
          cur = (idx >= 0 && idx < list.size()) ? list.get(idx) : null;
        } catch (NumberFormatException ex) {
          return null;
        }
      } else {
        return null;
      }
    }
    return cur;
  }

  private static String interpolateToken(
      String fullMatch,
      String rawPath,
      Map<String, Object> scope,
      String missingPolicy,
      Function<Object, String> formatter
  ) {
    Object resolved = resolveDotPath(scope, rawPath);
    if (resolved == null) {
      if ("throw".equals(missingPolicy)) {
        throw new IllegalArgumentException("Missing template placeholder value for \"" + rawPath + "\".");
      }
      if ("keep".equals(missingPolicy)) {
        return fullMatch;
      }
      return "";
    }
    return formatter != null ? formatter.apply(resolved) : String.valueOf(resolved);
  }

  private static List<TextRunSpan> collectRuns(String pXml, StringBuilder fullTextOut) {
    List<TextRunSpan> runs = new ArrayList<>();
    Matcher rm = RUN_RE.matcher(pXml);
    while (rm.find()) {
      String runXml = rm.group();
      Matcher tm = T_TAG_RE.matcher(runXml);
      if (!tm.find()) continue;
      String text = decodeXmlEntities(tm.group(2));
      int start = fullTextOut.length();
      fullTextOut.append(text);
      runs.add(new TextRunSpan(
          rm.start(), rm.end(), runXml, tm.group(0),
          tm.group(1) != null ? tm.group(1) : "", text, start, fullTextOut.length()
      ));
    }
    return runs;
  }

  private static String rebuildRun(TextRunSpan span, String newText) {
    boolean preserve = (!newText.isEmpty() && (Character.isWhitespace(newText.charAt(0)) || Character.isWhitespace(newText.charAt(newText.length() - 1))))
        || span.tAttrs().contains("preserve");
    String attrs = preserve ? " xml:space=\"preserve\"" : "";
    String replacement = "<a:t" + attrs + ">" + escapeXml(newText) + "</a:t>";
    int idx = span.runXml().indexOf(span.tFullMatch());
    return span.runXml().substring(0, idx) + replacement + span.runXml().substring(idx + span.tFullMatch().length());
  }

  static String replaceTokensInXml(
      String xml,
      Map<String, Object> scope,
      String missingPolicy,
      Function<Object, String> formatter
  ) {
    if (xml == null || !xml.contains("{{")) return xml;
    Matcher pm = PARA_RE.matcher(xml);
    StringBuilder outXml = new StringBuilder(xml.length());
    while (pm.find()) {
      String pXml = pm.group();
      StringBuilder fullTextSb = new StringBuilder();
      List<TextRunSpan> runs = collectRuns(pXml, fullTextSb);
      String fullText = fullTextSb.toString();
      if (runs.isEmpty() || !fullText.contains("{{")) {
        pm.appendReplacement(outXml, Matcher.quoteReplacement(pXml));
        continue;
      }

      List<TokenSpan> matches = new ArrayList<>();
      Matcher tm = TOKEN_RE.matcher(fullText);
      while (tm.find()) {
        String rep = interpolateToken(tm.group(0), tm.group(1).trim(), scope, missingPolicy, formatter);
        matches.add(new TokenSpan(tm.start(), tm.end(), rep));
      }
      if (matches.isEmpty()) {
        pm.appendReplacement(outXml, Matcher.quoteReplacement(pXml));
        continue;
      }

      String[] updatedTexts = new String[runs.size()];
      for (int i = 0; i < runs.size(); i++) updatedTexts[i] = runs.get(i).text();

      for (int mi = matches.size() - 1; mi >= 0; mi--) {
        TokenSpan match = matches.get(mi);
        int startRunIdx = -1;
        int endRunIdx = -1;
        for (int r = 0; r < runs.size(); r++) {
          TextRunSpan span = runs.get(r);
          if (startRunIdx < 0 && match.start() >= span.textStart() && match.start() < span.textEnd()) startRunIdx = r;
          if (match.end() > span.textStart() && match.end() <= span.textEnd()) {
            endRunIdx = r;
            break;
          }
        }
        if (startRunIdx < 0 || endRunIdx < 0) continue;

        int localStart = match.start() - runs.get(startRunIdx).textStart();
        int localEnd = match.end() - runs.get(endRunIdx).textStart();
        if (startRunIdx == endRunIdx) {
          String cur = updatedTexts[startRunIdx];
          updatedTexts[startRunIdx] = cur.substring(0, localStart) + match.replacement() + cur.substring(localEnd);
        } else {
          updatedTexts[startRunIdx] = updatedTexts[startRunIdx].substring(0, localStart) + match.replacement();
          for (int r = startRunIdx + 1; r < endRunIdx; r++) updatedTexts[r] = "";
          updatedTexts[endRunIdx] = updatedTexts[endRunIdx].substring(localEnd);
        }
      }

      StringBuilder nextPara = new StringBuilder(pXml.length());
      int cursor = 0;
      for (int i = 0; i < runs.size(); i++) {
        TextRunSpan span = runs.get(i);
        nextPara.append(pXml, cursor, span.xmlStart());
        nextPara.append(rebuildRun(span, updatedTexts[i]));
        cursor = span.xmlEnd();
      }
      nextPara.append(pXml, cursor, pXml.length());
      pm.appendReplacement(outXml, Matcher.quoteReplacement(nextPara.toString()));
    }
    pm.appendTail(outXml);
    return outXml.toString();
  }

  static List<String> collectPlaceholdersInXml(String xml) {
    Set<String> found = new LinkedHashSet<>();
    Matcher pm = PARA_RE.matcher(xml);
    while (pm.find()) {
      StringBuilder fullText = new StringBuilder();
      collectRuns(pm.group(), fullText);
      String text = fullText.toString();
      if (!text.contains("{{")) continue;
      Matcher tm = TOKEN_RE.matcher(text);
      while (tm.find()) {
        found.add(tm.group(1).trim());
      }
    }
    return List.copyOf(found);
  }

  private static String patchTableRowCells(String rowXml, List<String> values) {
    Matcher cm = TC_RE.matcher(rowXml);
    StringBuilder out = new StringBuilder(rowXml.length());
    int cellIdx = 0;
    while (cm.find()) {
      String tcXml = cm.group();
      String val = cellIdx < values.size() && values.get(cellIdx) != null ? values.get(cellIdx) : "";
      cellIdx++;

      Matcher tm = T_TAG_RE.matcher(tcXml);
      StringBuilder nextTc = new StringBuilder(tcXml.length());
      boolean replacedFirst = false;
      while (tm.find()) {
        if (!replacedFirst) {
          replacedFirst = true;
          boolean preserve = (!val.isEmpty() && (Character.isWhitespace(val.charAt(0)) || Character.isWhitespace(val.charAt(val.length() - 1))))
              || (tm.group(1) != null && tm.group(1).contains("preserve"));
          String attrs = preserve ? " xml:space=\"preserve\"" : "";
          tm.appendReplacement(nextTc, Matcher.quoteReplacement("<a:t" + attrs + ">" + escapeXml(val) + "</a:t>"));
        } else {
          tm.appendReplacement(nextTc, "<a:t></a:t>");
        }
      }
      tm.appendTail(nextTc);
      String resTc = nextTc.toString();
      if (!replacedFirst && resTc.contains("<a:p")) {
        resTc = resTc.replaceFirst(
            "<a:p\\b([^>]*)>([\\s\\S]*?)</a:p>",
            Matcher.quoteReplacement("<a:p><a:r><a:rPr lang=\"en-US\" dirty=\"0\"/><a:t>" + escapeXml(val) + "</a:t></a:r></a:p>")
        );
      }
      cm.appendReplacement(out, Matcher.quoteReplacement(resTc));
    }
    cm.appendTail(out);
    return out.toString();
  }

  static String patchSlideTablesXml(String slideXml, List<PptxTemplateFiller.TablePatch> patches) {
    if (patches == null || patches.isEmpty() || !slideXml.contains("<a:tbl>")) return slideXml;

    Matcher tblM = TBL_RE.matcher(slideXml);
    StringBuilder out = new StringBuilder(slideXml.length());
    int currentIdx = 0;
    while (tblM.find()) {
      String tblXml = tblM.group();
      int idx = currentIdx++;
      String decodedText = decodeXmlEntities(tblXml.replaceAll("<[^>]+>", " "));

      PptxTemplateFiller.TablePatch matched = null;
      for (var p : patches) {
        if ((p.tableIndex() != null && p.tableIndex() == idx)
            || (p.matchToken() != null && decodedText.contains(p.matchToken()))
            || (p.tableIndex() == null && p.matchToken() == null && idx == 0)) {
          matched = p;
          break;
        }
      }
      if (matched == null) {
        tblM.appendReplacement(out, Matcher.quoteReplacement(tblXml));
        continue;
      }

      List<int[]> rowBounds = new ArrayList<>();
      List<String> rowXmls = new ArrayList<>();
      Matcher trM = TR_RE.matcher(tblXml);
      while (trM.find()) {
        rowBounds.add(new int[] { trM.start(), trM.end() });
        rowXmls.add(trM.group());
      }
      if (rowXmls.isEmpty()) {
        tblM.appendReplacement(out, Matcher.quoteReplacement(tblXml));
        continue;
      }

      String prefix = tblXml.substring(0, rowBounds.get(0)[0]);
      String suffix = tblXml.substring(rowBounds.get(rowBounds.size() - 1)[1]);
      boolean hasExplicitHeader = rowXmls.size() >= 2;
      String headerRow = hasExplicitHeader
          ? (matched.headers() != null ? patchTableRowCells(rowXmls.get(0), matched.headers()) : rowXmls.get(0))
          : (matched.headers() != null ? patchTableRowCells(rowXmls.get(0), matched.headers()) : "");

      String templateRow = rowXmls.get(hasExplicitHeader ? 1 : 0);
      StringBuilder bodyRows = new StringBuilder();
      for (var cells : matched.rows()) {
        List<String> strCells = cells.stream().map(v -> v == null ? "" : String.valueOf(v)).toList();
        bodyRows.append(patchTableRowCells(templateRow, strCells));
      }
      tblM.appendReplacement(out, Matcher.quoteReplacement(prefix + headerRow + bodyRows + suffix));
    }
    tblM.appendTail(out);
    return out.toString();
  }

  static String updateContentTypesXml(
      String xml,
      List<String> slideParts,
      List<String> removedParts,
      boolean hasPng,
      boolean hasJpeg
  ) {
    String out = xml;
    if (hasPng && !out.toLowerCase().contains("extension=\"png\"")) {
      out = out.replace("</Types>", "  <Default Extension=\"png\" ContentType=\"image/png\"/>\n</Types>");
    }
    if (hasJpeg && !out.toLowerCase().contains("extension=\"jp")) {
      out = out.replace("</Types>", "  <Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>\n</Types>");
    }
    for (String rem : removedParts) {
      String partPath = rem.startsWith("/") ? rem : "/" + rem;
      out = out.replaceAll("(?i)\\s*<Override\\b[^>]*PartName=\"" + Pattern.quote(partPath) + "\"[^>]*/>", "");
    }
    for (String sp : slideParts) {
      String partPath = sp.startsWith("/") ? sp : "/" + sp;
      if (!out.contains("PartName=\"" + partPath + "\"")) {
        out = out.replace("</Types>",
            "  <Override PartName=\"" + partPath + "\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>\n</Types>");
      }
    }
    return out;
  }

  static void updatePresentationManifests(
      Map<String, byte[]> entries,
      String presXml,
      String presRelsXml,
      List<ParsedPresentationSlide> finalSlides
  ) {
    List<ParsedRelationship> nextRels = new ArrayList<>();
    for (ParsedRelationship r : parseRelationshipsXml(presRelsXml)) {
      if (!SLIDE_REL_TYPE.equals(r.type())) nextRels.add(r);
    }
    StringBuilder sldIds = new StringBuilder();
    for (ParsedPresentationSlide s : finalSlides) {
      String relTarget = s.partName().startsWith("ppt/") ? s.partName().substring(4) : s.partName();
      nextRels.add(new ParsedRelationship(s.rId(), SLIDE_REL_TYPE, relTarget));
      sldIds.append("<p:sldId id=\"").append(s.id()).append("\" r:id=\"").append(s.rId()).append("\"/>");
    }
    String nextPresXml = SLD_ID_LST_RE.matcher(presXml).find()
        ? SLD_ID_LST_RE.matcher(presXml).replaceFirst("<p:sldIdLst>" + sldIds + "</p:sldIdLst>")
        : presXml.replace("</p:presentation>", "  <p:sldIdLst>" + sldIds + "</p:sldIdLst>\n</p:presentation>");

    entries.put("ppt/presentation.xml", nextPresXml.getBytes(StandardCharsets.UTF_8));
    entries.put("ppt/_rels/presentation.xml.rels", serializeRelationshipsXml(nextRels).getBytes(StandardCharsets.UTF_8));
  }

  static void updateAppAndCoreProps(Map<String, byte[]> entries, int slideCount, String title, String author) {
    byte[] appBytes = entries.get("docProps/app.xml");
    if (appBytes != null) {
      String appXml = new String(appBytes, StandardCharsets.UTF_8);
      String nextApp = appXml.contains("<Slides>")
          ? appXml.replaceAll("(?i)<Slides>\\d+</Slides>", "<Slides>" + slideCount + "</Slides>")
          : appXml.replace("</Properties>", "  <Slides>" + slideCount + "</Slides>\n</Properties>");
      entries.put("docProps/app.xml", nextApp.getBytes(StandardCharsets.UTF_8));
    }
    byte[] coreBytes = entries.get("docProps/core.xml");
    if (coreBytes != null && (title != null || author != null)) {
      String coreXml = new String(coreBytes, StandardCharsets.UTF_8);
      if (title != null) {
        coreXml = coreXml.contains("<dc:title>")
            ? coreXml.replaceAll("(?i)<dc:title>[\\s\\S]*?</dc:title>", Matcher.quoteReplacement("<dc:title>" + escapeXml(title) + "</dc:title>"))
            : coreXml.replace("</cp:coreProperties>", "  <dc:title>" + escapeXml(title) + "</dc:title>\n</cp:coreProperties>");
      }
      if (author != null) {
        coreXml = coreXml.contains("<dc:creator>")
            ? coreXml.replaceAll("(?i)<dc:creator>[\\s\\S]*?</dc:creator>", Matcher.quoteReplacement("<dc:creator>" + escapeXml(author) + "</dc:creator>"))
            : coreXml.replace("</cp:coreProperties>", "  <dc:creator>" + escapeXml(author) + "</dc:creator>\n</cp:coreProperties>");
      }
      entries.put("docProps/core.xml", coreXml.getBytes(StandardCharsets.UTF_8));
    }
  }
}
