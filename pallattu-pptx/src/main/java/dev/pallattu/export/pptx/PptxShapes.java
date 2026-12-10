package dev.pallattu.export.pptx;

import static dev.pallattu.export.pptx.XmlSupport.escapeXml;

import dev.pallattu.export.core.ExportBlock;
import dev.pallattu.export.core.ExportResolvedTheme;
import dev.pallattu.export.core.ExportValueFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

final class PptxShapes {
  static final int EMU_PER_INCH = 914400;
  static final int EMU_PER_PT = 12700;
  static final int EMU_PER_PX = 9525;

  record SlideRect(int x, int y, int w, int h) {}

  record PaddingEmu(int l, int t, int r, int b) {}

  record TextParagraphSpec(
      String text,
      boolean bullet,
      boolean bold,
      boolean italic,
      double fontSizePt,
      String colorHex,
      String align,
      Double spaceAfterPt
  ) {
    static TextParagraphSpec of(String text, double fontSizePt, boolean bold, String colorHex, String align) {
      return new TextParagraphSpec(text, false, bold, false, fontSizePt, colorHex, align, null);
    }
  }

  private PptxShapes() {}

  private static String mapAlign(String align) {
    if ("center".equals(align)) return "ctr";
    if ("right".equals(align)) return "r";
    return "l";
  }

  private static String buildParagraphXml(TextParagraphSpec p, String defaultFont) {
    String align = mapAlign(p.align());
    int sz = (int) Math.round((p.fontSizePt() > 0 ? p.fontSizePt() : 12.0) * 100.0);
    String boldAttr = p.bold() ? " b=\"1\"" : "";
    String italicAttr = p.italic() ? " i=\"1\"" : "";
    String colorHex = p.colorHex() != null ? p.colorHex() : "0F172A";
    String font = escapeXml(defaultFont);
    String pPrAttrs = p.bullet() ? "algn=\"" + align + "\" marL=\"228600\" indent=\"-228600\"" : "algn=\"" + align + "\"";
    String spaceAfterXml = p.spaceAfterPt() != null
        ? "<a:spcAft><a:spcPts val=\"" + Math.round(p.spaceAfterPt() * 100.0) + "\"/></a:spcAft>"
        : "";
    String bulletXml = p.bullet() ? "<a:buChar char=\"\u2022\"/>" : "";
    String rPrXml = "<a:rPr lang=\"en-US\" sz=\"" + sz + "\"" + boldAttr + italicAttr
        + " dirty=\"0\"><a:solidFill><a:srgbClr val=\"" + colorHex + "\"/></a:solidFill>"
        + "<a:latin typeface=\"" + font + "\"/></a:rPr>";
    return "<a:p><a:pPr " + pPrAttrs + ">" + spaceAfterXml + bulletXml + "</a:pPr>"
        + "<a:r>" + rPrXml + "<a:t>" + escapeXml(p.text()) + "</a:t></a:r></a:p>";
  }

  static String buildTextBoxXml(
      int id,
      String name,
      SlideRect rect,
      String fontFamily,
      List<TextParagraphSpec> paragraphs,
      String fillHex,
      String borderHex,
      double borderPt,
      boolean roundRect,
      PaddingEmu pad,
      String verticalAlign
  ) {
    String geom = roundRect ? "roundRect" : "rect";
    String avLst = roundRect ? "<a:avLst><a:gd name=\"adj\" fmla=\"val 6000\"/></a:avLst>" : "<a:avLst/>";
    String fillXml = fillHex != null ? "<a:solidFill><a:srgbClr val=\"" + fillHex + "\"/></a:solidFill>" : "<a:noFill/>";
    String lnXml = borderHex != null
        ? "<a:ln w=\"" + Math.round((borderPt > 0 ? borderPt : 1.0) * EMU_PER_PT)
            + "\"><a:solidFill><a:srgbClr val=\"" + borderHex + "\"/></a:solidFill></a:ln>"
        : "";
    PaddingEmu p = pad != null ? pad : new PaddingEmu(72000, 45000, 72000, 45000);
    String anchor = verticalAlign != null ? verticalAlign : "t";

    StringBuilder pXml = new StringBuilder();
    if (paragraphs.isEmpty()) {
      pXml.append("<a:p><a:endParaRPr lang=\"en-US\"/></a:p>");
    } else {
      for (TextParagraphSpec spec : paragraphs) {
        pXml.append(buildParagraphXml(spec, fontFamily));
      }
    }

    return """
        <p:sp>
          <p:nvSpPr>
            <p:cNvPr id="%d" name="%s"/>
            <p:cNvSpPr txBox="1"/>
            <p:nvPr/>
          </p:nvSpPr>
          <p:spPr>
            <a:xfrm><a:off x="%d" y="%d"/><a:ext cx="%d" cy="%d"/></a:xfrm>
            <a:prstGeom prst="%s">%s</a:prstGeom>
            %s
            %s
          </p:spPr>
          <p:txBody>
            <a:bodyPr wrap="square" anchor="%s" lIns="%d" tIns="%d" rIns="%d" bIns="%d"/>
            <a:lstStyle/>
            %s
          </p:txBody>
        </p:sp>""".formatted(
        id, escapeXml(name), rect.x(), rect.y(), rect.w(), rect.h(),
        geom, avLst, fillXml, lnXml, anchor, p.l(), p.t(), p.r(), p.b(), pXml.toString()
    );
  }

  static String buildAccentBarXml(int id, String name, SlideRect rect, String fillHex) {
    return """
        <p:sp>
          <p:nvSpPr><p:cNvPr id="%d" name="%s"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
          <p:spPr>
            <a:xfrm><a:off x="%d" y="%d"/><a:ext cx="%d" cy="%d"/></a:xfrm>
            <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
            <a:solidFill><a:srgbClr val="%s"/></a:solidFill>
            <a:ln><a:noFill/></a:ln>
          </p:spPr>
        </p:sp>""".formatted(id, escapeXml(name), rect.x(), rect.y(), rect.w(), rect.h(), fillHex);
  }

  static List<String> buildKpiRowXml(
      ExportBlock.KpiRowBlock block,
      SlideRect rect,
      ExportResolvedTheme theme,
      IntSupplier nextId
  ) {
    int count = block.items().size();
    int gap = (int) Math.round(0.16 * EMU_PER_INCH);
    int cardWidth = Math.max(EMU_PER_INCH, (rect.w() - gap * (count - 1)) / count);
    List<String> shapes = new ArrayList<>(count);

    for (int i = 0; i < count; i++) {
      var item = block.items().get(i);
      int cardX = rect.x() + i * (cardWidth + gap);
      String deltaColor = "positive".equals(item.tone())
          ? theme.positive()
          : "negative".equals(item.tone()) ? theme.negative() : theme.mutedText();

      List<TextParagraphSpec> pars = new ArrayList<>();
      pars.add(new TextParagraphSpec(item.label(), false, false, false, 10, theme.mutedText(), "left", 4.0));
      pars.add(new TextParagraphSpec(item.value(), false, true, false, 20, theme.text(), "left", item.delta() != null ? 3.0 : 0.0));
      if (item.delta() != null && !item.delta().isEmpty()) {
        pars.add(new TextParagraphSpec(item.delta(), false, true, false, 10, deltaColor, "left", null));
      }

      shapes.add(buildTextBoxXml(
          nextId.getAsInt(),
          "KPI Card " + (i + 1),
          new SlideRect(cardX, rect.y(), cardWidth, rect.h()),
          theme.fontFamily(),
          pars,
          theme.surface(),
          theme.border(),
          0.75,
          true,
          new PaddingEmu(110000, 85000, 110000, 85000),
          "ctr"
      ));
    }
    return shapes;
  }

  private static String buildTableCellXml(
      String text,
      String align,
      String fontFamily,
      double fontSizePt,
      boolean bold,
      String textHex,
      String fillHex,
      String borderHex,
      String topAccentHex
  ) {
    String topBorder = topAccentHex != null
        ? "<a:lnT w=\"19050\"><a:solidFill><a:srgbClr val=\"" + topAccentHex + "\"/></a:solidFill></a:lnT>"
        : "<a:lnT w=\"6350\"><a:solidFill><a:srgbClr val=\"" + borderHex + "\"/></a:solidFill></a:lnT>";
    String sideBorder = "<a:solidFill><a:srgbClr val=\"" + borderHex + "\"/></a:solidFill>";
    String pXml = buildParagraphXml(TextParagraphSpec.of(text, fontSizePt, bold, textHex, align), fontFamily);

    return "<a:tc><a:txBody><a:bodyPr wrap=\"square\"/><a:lstStyle/>" + pXml + "</a:txBody>"
        + "<a:tcPr marL=\"82000\" marR=\"82000\" marT=\"50000\" marB=\"50000\" anchor=\"ctr\">"
        + "<a:lnL w=\"6350\">" + sideBorder + "</a:lnL>"
        + "<a:lnR w=\"6350\">" + sideBorder + "</a:lnR>"
        + topBorder
        + "<a:lnB w=\"6350\">" + sideBorder + "</a:lnB>"
        + "<a:solidFill><a:srgbClr val=\"" + fillHex + "\"/></a:solidFill>"
        + "</a:tcPr></a:tc>";
  }

  static String buildTableXml(
      int id,
      String name,
      ExportBlock.TableBlock block,
      List<Map<String, Object>> rowsSlice,
      boolean includeHeader,
      boolean includeTotals,
      SlideRect rect,
      int rowHeightEmu,
      ExportResolvedTheme theme,
      String locale
  ) {
    double weightSum = 0.0;
    for (var col : block.columns()) {
      weightSum += col.widthRatio() != null && col.widthRatio() > 0 ? col.widthRatio() : 1.0;
    }
    if (weightSum <= 0) weightSum = 1.0;

    StringBuilder gridCols = new StringBuilder();
    for (var col : block.columns()) {
      double w = col.widthRatio() != null && col.widthRatio() > 0 ? col.widthRatio() : 1.0;
      int colW = Math.max(360000, (int) Math.floor((rect.w() * w) / weightSum));
      gridCols.append("<a:gridCol w=\"").append(colW).append("\"/>");
    }

    StringBuilder rowsXml = new StringBuilder();
    if (includeHeader) {
      rowsXml.append("<a:tr h=\"").append(rowHeightEmu).append("\">");
      for (var col : block.columns()) {
        rowsXml.append(buildTableCellXml(
            col.label(), col.align(), theme.fontFamily(), 10.5, true,
            theme.tableHeaderText(), theme.tableHeaderBg(), theme.border(), null
        ));
      }
      rowsXml.append("</a:tr>");
    }

    for (int i = 0; i < rowsSlice.size(); i++) {
      Map<String, Object> row = rowsSlice.get(i);
      String fillHex = (i % 2 == 1) ? theme.surfaceAlt() : theme.background();
      rowsXml.append("<a:tr h=\"").append(rowHeightEmu).append("\">");
      for (var col : block.columns()) {
        String cellText = ExportValueFormatter.formatTableCellValue(row.get(col.key()), col.format(), locale);
        rowsXml.append(buildTableCellXml(
            cellText, col.align(), theme.fontFamily(), 10.0, false,
            theme.text(), fillHex, theme.border(), null
        ));
      }
      rowsXml.append("</a:tr>");
    }

    boolean hasTotals = includeTotals && block.totalsRow() != null;
    if (hasTotals) {
      rowsXml.append("<a:tr h=\"").append(rowHeightEmu).append("\">");
      for (var col : block.columns()) {
        String totalText = ExportValueFormatter.formatTableCellValue(block.totalsRow().get(col.key()), col.format(), locale);
        rowsXml.append(buildTableCellXml(
            totalText, col.align(), theme.fontFamily(), 10.5, true,
            theme.text(), theme.surface(), theme.border(), theme.accent()
        ));
      }
      rowsXml.append("</a:tr>");
    }

    String lastRowAttr = hasTotals ? " lastRow=\"1\"" : "";
    return """
        <p:graphicFrame>
          <p:nvGraphicFramePr>
            <p:cNvPr id="%d" name="%s"/>
            <p:cNvGraphicFramePr><a:graphicFrameLocks noGrp="1"/></p:cNvGraphicFramePr>
            <p:nvPr/>
          </p:nvGraphicFramePr>
          <p:xfrm><a:off x="%d" y="%d"/><a:ext cx="%d" cy="%d"/></p:xfrm>
          <a:graphic>
            <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/table">
              <a:tbl>
                <a:tblPr firstRow="1" bandRow="1"%s/>
                <a:tblGrid>%s</a:tblGrid>
                %s
              </a:tbl>
            </a:graphicData>
          </a:graphic>
        </p:graphicFrame>""".formatted(
        id, escapeXml(name), rect.x(), rect.y(), rect.w(), rect.h(),
        lastRowAttr, gridCols.toString(), rowsXml.toString()
    );
  }

  static SlideRect fitImageBox(SlideRect box, Integer naturalW, Integer naturalH, String fit) {
    if (naturalW == null || naturalH == null || naturalW <= 0 || naturalH <= 0) {
      return box;
    }
    double natW = naturalW * (double) EMU_PER_PX;
    double natH = naturalH * (double) EMU_PER_PX;
    double scaleX = box.w() / natW;
    double scaleY = box.h() / natH;
    double rawScale = "cover".equals(fit) ? Math.max(scaleX, scaleY) : Math.min(scaleX, scaleY);
    double scale = "scaleDown".equals(fit) ? Math.min(1.0, rawScale) : rawScale;
    int w = Math.min(box.w(), (int) Math.round(natW * scale));
    int h = Math.min(box.h(), (int) Math.round(natH * scale));
    int x = box.x() + (box.w() - w) / 2;
    int y = box.y() + (box.h() - h) / 2;
    return new SlideRect(x, y, w, h);
  }

  static String buildPictureXml(int id, String name, String alt, String rId, SlideRect rect) {
    return """
        <p:pic>
          <p:nvPicPr>
            <p:cNvPr id="%d" name="%s" descr="%s"/>
            <p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr>
            <p:nvPr/>
          </p:nvPicPr>
          <p:blipFill>
            <a:blip r:embed="%s"/>
            <a:stretch><a:fillRect/></a:stretch>
          </p:blipFill>
          <p:spPr>
            <a:xfrm><a:off x="%d" y="%d"/><a:ext cx="%d" cy="%d"/></a:xfrm>
            <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
          </p:spPr>
        </p:pic>""".formatted(id, escapeXml(name), escapeXml(alt), rId, rect.x(), rect.y(), rect.w(), rect.h());
  }

  static String buildSvgPlaceholderXml(ExportBlock.SvgBlock block, SlideRect rect, ExportResolvedTheme theme, IntSupplier nextId) {
    String subtitle = block.caption() != null ? block.caption() : "No PNG fallback provided for offline SVG rasterization.";
    List<TextParagraphSpec> pars = List.of(
        new TextParagraphSpec("Vector Graphic: " + block.alt(), false, true, false, 12, theme.text(), "center", 4.0),
        new TextParagraphSpec(subtitle, false, false, false, 10, theme.mutedText(), "center", null)
    );
    return buildTextBoxXml(
        nextId.getAsInt(), "SVG Placeholder", rect, theme.fontFamily(), pars,
        theme.surface(), theme.border(), 1.0, true, null, "ctr"
    );
  }
}
