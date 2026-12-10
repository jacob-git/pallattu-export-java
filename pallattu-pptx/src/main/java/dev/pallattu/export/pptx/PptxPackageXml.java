package dev.pallattu.export.pptx;

import static dev.pallattu.export.pptx.XmlSupport.escapeXml;

import dev.pallattu.export.core.ExportResolvedTheme;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class PptxPackageXml {
  record ImageRel(String rId, String mediaFileName) {}

  static final class SlideDraft {
    final boolean isCover;
    final List<String> shapes = new ArrayList<>();
    final List<ImageRel> imageRels = new ArrayList<>();
    final List<String> notesParts = new ArrayList<>();
    boolean hasBodyContent;

    SlideDraft(boolean isCover) {
      this.isCover = isCover;
    }
  }

  record MediaEntry(String fileName, String mimeType, byte[] bytes, Integer naturalWidth, Integer naturalHeight) {}

  private PptxPackageXml() {}

  private static byte[] utf8(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  static byte[] assemblePackage(
      String title,
      String author,
      String createdAt,
      ExportResolvedTheme theme,
      int slideWidth,
      int slideHeight,
      String slideSizeType,
      List<SlideDraft> slides,
      List<MediaEntry> media
  ) {
    int slideCount = slides.size();
    List<Integer> notesSlideNumbers = new ArrayList<>();
    for (int i = 0; i < slides.size(); i++) {
      if (!slides.get(i).notesParts.isEmpty()) {
        notesSlideNumbers.add(i + 1);
      }
    }
    boolean hasNotesMaster = !notesSlideNumbers.isEmpty();
    boolean hasPng = media.stream().anyMatch(m -> "image/png".equals(m.mimeType()));
    boolean hasJpeg = media.stream().anyMatch(m -> "image/jpeg".equals(m.mimeType()));

    Map<String, byte[]> entries = new LinkedHashMap<>();
    entries.put("[Content_Types].xml", utf8(buildContentTypesXml(slideCount, notesSlideNumbers, hasPng, hasJpeg)));
    entries.put("_rels/.rels", utf8(buildRootRelsXml()));
    entries.put("docProps/core.xml", utf8(buildCorePropsXml(title, author, createdAt)));
    entries.put("docProps/app.xml", utf8(buildAppPropsXml(slideCount)));
    entries.put("ppt/presentation.xml", utf8(buildPresentationXml(slideCount, slideWidth, slideHeight, slideSizeType, hasNotesMaster)));
    entries.put("ppt/_rels/presentation.xml.rels", utf8(buildPresentationRelsXml(slideCount, hasNotesMaster)));
    entries.put("ppt/theme/theme1.xml", utf8(buildThemeXml(theme)));
    entries.put("ppt/slideMasters/slideMaster1.xml", utf8(buildSlideMasterXml()));
    entries.put("ppt/slideMasters/_rels/slideMaster1.xml.rels", utf8(buildSlideMasterRelsXml()));
    entries.put("ppt/slideLayouts/slideLayout1.xml", utf8(buildSlideLayoutXml()));
    entries.put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", utf8(buildSlideLayoutRelsXml()));

    if (hasNotesMaster) {
      entries.put("ppt/notesMasters/notesMaster1.xml", utf8(buildNotesMasterXml()));
      entries.put("ppt/notesMasters/_rels/notesMaster1.xml.rels", utf8(buildNotesMasterRelsXml()));
    }

    for (int i = 0; i < slides.size(); i++) {
      int num = i + 1;
      SlideDraft slide = slides.get(i);
      Integer notesNum = slide.notesParts.isEmpty() ? null : num;
      entries.put("ppt/slides/slide" + num + ".xml", utf8(buildSlideXml(theme.background(), slide.shapes)));
      entries.put("ppt/slides/_rels/slide" + num + ".xml.rels", utf8(buildSlideRelsXml(slide.imageRels, notesNum)));
      if (notesNum != null) {
        entries.put("ppt/notesSlides/notesSlide" + notesNum + ".xml", utf8(buildNotesSlideXml(String.join("\n\n", slide.notesParts))));
        entries.put("ppt/notesSlides/_rels/notesSlide" + notesNum + ".xml.rels", utf8(buildNotesSlideRelsXml(notesNum)));
      }
    }

    for (MediaEntry m : media) {
      entries.put("ppt/media/" + m.fileName(), m.bytes());
    }

    return PptxZipSupport.writeZip(entries);
  }

  private static String buildContentTypesXml(int slideCount, List<Integer> notesSlideNumbers, boolean hasPng, boolean hasJpeg) {
    List<String> defaults = new ArrayList<>();
    defaults.add("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>");
    defaults.add("<Default Extension=\"xml\" ContentType=\"application/xml\"/>");
    if (hasPng) defaults.add("<Default Extension=\"png\" ContentType=\"image/png\"/>");
    if (hasJpeg) defaults.add("<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>");

    List<String> overrides = new ArrayList<>();
    overrides.add("<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>");
    overrides.add("<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>");
    overrides.add("<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>");
    overrides.add("<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>");
    overrides.add("<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>");
    overrides.add("<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/>");
    for (int i = 1; i <= slideCount; i++) {
      overrides.add("<Override PartName=\"/ppt/slides/slide" + i + ".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>");
    }
    if (!notesSlideNumbers.isEmpty()) {
      overrides.add("<Override PartName=\"/ppt/notesMasters/notesMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.notesMaster+xml\"/>");
      for (int num : notesSlideNumbers) {
        overrides.add("<Override PartName=\"/ppt/notesSlides/notesSlide" + num + ".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.notesSlide+xml\"/>");
      }
    }
    return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
        + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">\n  "
        + String.join("\n  ", defaults) + "\n  " + String.join("\n  ", overrides) + "\n</Types>";
  }

  private static String buildRootRelsXml() {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
          <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>
        </Relationships>""";
  }

  private static String buildCorePropsXml(String title, String author, String createdAt) {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
          <dc:title>%s</dc:title>
          <dc:creator>%s</dc:creator>
          <cp:lastModifiedBy>%s</cp:lastModifiedBy>
          <dcterms:created xsi:type="dcterms:W3CDTF">%s</dcterms:created>
          <dcterms:modified xsi:type="dcterms:W3CDTF">%s</dcterms:modified>
        </cp:coreProperties>""".formatted(
        escapeXml(title), escapeXml(author), escapeXml(author), escapeXml(createdAt), escapeXml(createdAt)
    );
  }

  private static String buildAppPropsXml(int slideCount) {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">
          <Application>Pallattu Export</Application>
          <Slides>%d</Slides>
          <ScaleCrop>false</ScaleCrop>
        </Properties>""".formatted(slideCount);
  }

  private static String buildPresentationXml(int slideCount, int widthEmu, int heightEmu, String sizeType, boolean hasNotesMaster) {
    int firstSlideRId = hasNotesMaster ? 4 : 3;
    StringBuilder sldIds = new StringBuilder();
    for (int i = 0; i < slideCount; i++) {
      sldIds.append("<p:sldId id=\"").append(256 + i).append("\" r:id=\"rId").append(firstSlideRId + i).append("\"/>");
    }
    String notesMasterXml = hasNotesMaster ? "<p:notesMasterIdLst><p:notesMasterId r:id=\"rId2\"/></p:notesMasterIdLst>" : "";
    String typeAttr = sizeType != null ? " type=\"" + sizeType + "\"" : "";
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" saveSubsetFonts="1">
          <p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>
          %s
          <p:sldIdLst>%s</p:sldIdLst>
          <p:sldSz cx="%d" cy="%d"%s/>
          <p:notesSz cx="6858000" cy="9144000"/>
          <p:defaultTextStyle><a:defPPr><a:defRPr lang="en-US"/></a:defPPr></p:defaultTextStyle>
        </p:presentation>""".formatted(notesMasterXml, sldIds.toString(), widthEmu, heightEmu, typeAttr);
  }

  private static String buildPresentationRelsXml(int slideCount, boolean hasNotesMaster) {
    List<String> rels = new ArrayList<>();
    rels.add("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>");
    int nextRId = 2;
    if (hasNotesMaster) {
      rels.add("<Relationship Id=\"rId" + nextRId++ + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesMaster\" Target=\"notesMasters/notesMaster1.xml\"/>");
    }
    rels.add("<Relationship Id=\"rId" + nextRId++ + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"theme/theme1.xml\"/>");
    for (int i = 1; i <= slideCount; i++) {
      rels.add("<Relationship Id=\"rId" + nextRId++ + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide" + i + ".xml\"/>");
    }
    return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n  "
        + String.join("\n  ", rels) + "\n</Relationships>";
  }

  private static String buildThemeXml(ExportResolvedTheme theme) {
    String font = escapeXml(theme.fontFamily());
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Pallattu Export Theme">
          <a:themeElements>
            <a:clrScheme name="Pallattu">
              <a:dk1><a:srgbClr val="%s"/></a:dk1>
              <a:lt1><a:srgbClr val="%s"/></a:lt1>
              <a:dk2><a:srgbClr val="%s"/></a:dk2>
              <a:lt2><a:srgbClr val="%s"/></a:lt2>
              <a:accent1><a:srgbClr val="%s"/></a:accent1>
              <a:accent2><a:srgbClr val="%s"/></a:accent2>
              <a:accent3><a:srgbClr val="%s"/></a:accent3>
              <a:accent4><a:srgbClr val="%s"/></a:accent4>
              <a:accent5><a:srgbClr val="%s"/></a:accent5>
              <a:accent6><a:srgbClr val="%s"/></a:accent6>
              <a:hlink><a:srgbClr val="%s"/></a:hlink>
              <a:folHlink><a:srgbClr val="%s"/></a:folHlink>
            </a:clrScheme>
            <a:fontScheme name="CrossPlatform">
              <a:majorFont><a:latin typeface="%s"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont>
              <a:minorFont><a:latin typeface="%s"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont>
            </a:fontScheme>
            <a:fmtScheme name="Clean">
              <a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>
              <a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>
              <a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>
              <a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst>
            </a:fmtScheme>
          </a:themeElements>
        </a:theme>""".formatted(
        theme.text(), theme.background(), theme.mutedText(), theme.surface(),
        theme.accent(), theme.positive(), theme.warning(), theme.negative(), theme.border(), theme.mutedText(),
        theme.accent(), theme.mutedText(), font, font
    );
  }

  private static String buildSlideMasterXml() {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
          <p:cSld>
            <p:bg><p:bgRef idx="1001"><a:schemeClr val="bg1"/></p:bgRef></p:bg>
            <p:spTree>
              <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
              <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
            </p:spTree>
          </p:cSld>
          <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6"/>
          <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
        </p:sldMaster>""";
  }

  private static String buildSlideMasterRelsXml() {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
        </Relationships>""";
  }

  private static String buildSlideLayoutXml() {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank" preserve="1">
          <p:cSld name="Blank">
            <p:spTree>
              <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
              <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
            </p:spTree>
          </p:cSld>
          <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
        </p:sldLayout>""";
  }

  private static String buildSlideLayoutRelsXml() {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
        </Relationships>""";
  }

  private static String buildNotesMasterXml() {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:notesMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
          <p:cSld>
            <p:spTree>
              <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
              <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
            </p:spTree>
          </p:cSld>
          <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6"/>
        </p:notesMaster>""";
  }

  private static String buildNotesMasterRelsXml() {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
        </Relationships>""";
  }

  private static String buildNotesSlideXml(String notesText) {
    StringBuilder pars = new StringBuilder();
    for (String line : notesText.split("\\r?\\n")) {
      pars.append("<a:p><a:r><a:rPr lang=\"en-US\" sz=\"1200\" dirty=\"0\"/><a:t>")
          .append(escapeXml(line))
          .append("</a:t></a:r></a:p>");
    }
    if (pars.isEmpty()) {
      pars.append("<a:p><a:endParaRPr lang=\"en-US\"/></a:p>");
    }
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:notes xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
          <p:cSld>
            <p:spTree>
              <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
              <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
              <p:sp>
                <p:nvSpPr><p:cNvPr id="2" name="Notes Placeholder"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph type="body" idx="1"/></p:nvPr></p:nvSpPr>
                <p:spPr><a:xfrm><a:off x="685800" y="4343400"/><a:ext cx="5486400" cy="4114800"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></p:spPr>
                <p:txBody><a:bodyPr wrap="square"/><a:lstStyle/>%s</p:txBody>
              </p:sp>
            </p:spTree>
          </p:cSld>
          <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
        </p:notes>""".formatted(pars.toString());
  }

  private static String buildNotesSlideRelsXml(int slideNumber) {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesMaster" Target="../notesMasters/notesMaster1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="../slides/slide%d.xml"/>
        </Relationships>""".formatted(slideNumber);
  }

  private static String buildSlideXml(String bgHex, List<String> shapesXml) {
    return """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
          <p:cSld>
            <p:bg><p:bgPr><a:solidFill><a:srgbClr val="%s"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>
            <p:spTree>
              <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
              <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
              %s
            </p:spTree>
          </p:cSld>
          <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
        </p:sld>""".formatted(bgHex, String.join("\n      ", shapesXml));
  }

  private static String buildSlideRelsXml(List<ImageRel> imageRels, Integer notesSlideNumber) {
    List<String> rels = new ArrayList<>();
    rels.add("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>");
    for (ImageRel img : imageRels) {
      rels.add("<Relationship Id=\"" + img.rId() + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/" + img.mediaFileName() + "\"/>");
    }
    if (notesSlideNumber != null) {
      rels.add("<Relationship Id=\"rId" + (imageRels.size() + 2) + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesSlide\" Target=\"../notesSlides/notesSlide" + notesSlideNumber + ".xml\"/>");
    }
    return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">\n  "
        + String.join("\n  ", rels) + "\n</Relationships>";
  }
}
