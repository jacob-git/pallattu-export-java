package dev.pallattu.export.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExportTemplateRendererTest {
  @Test
  void interpolatesNestedPathsIndicesAndMissingPolicies() {
    Map<String, Object> scope = Map.of(
        "company", Map.of("name", "Northwind Traders"),
        "quarters", List.of(Map.of("label", "Q4", "revenue", 4200000))
    );

    String interpolated = ExportTemplateRenderer.interpolate(
        "{{ company.name }} - {{quarters.0.label}} ({{ quarters.0.revenue }})",
        scope,
        new ExportTemplateRenderer.RenderOptions(
            ExportTemplateRenderer.MissingPlaceholderPolicy.EMPTY,
            (val, path) -> path.endsWith("revenue") ? "$4.2M" : String.valueOf(val)
        )
    );
    assertEquals("Northwind Traders - Q4 ($4.2M)", interpolated);

    assertEquals("Hi ", ExportTemplateRenderer.interpolate(
        "Hi {{missing.key}}", scope, ExportTemplateRenderer.RenderOptions.defaults()));
    assertEquals("Hi {{missing.key}}", ExportTemplateRenderer.interpolate(
        "Hi {{missing.key}}",
        scope,
        new ExportTemplateRenderer.RenderOptions(ExportTemplateRenderer.MissingPlaceholderPolicy.KEEP, null)));
    assertThrows(IllegalArgumentException.class, () -> ExportTemplateRenderer.interpolate(
        "Hi {{missing.key}}",
        scope,
        new ExportTemplateRenderer.RenderOptions(ExportTemplateRenderer.MissingPlaceholderPolicy.THROW, null)));

    assertNull(ExportTemplateRenderer.resolvePath(scope, "__proto__.pollute"));
    assertNull(ExportTemplateRenderer.resolvePath(scope, "company.constructor"));
    assertNull(ExportTemplateRenderer.resolvePath(scope, "company.prototype"));
    assertNull(ExportTemplateRenderer.resolvePath(scope, "company.class"));
  }

  @Test
  void rendersConditionalsRepeatForAndCollectionBindings() {
    ExportTemplate.DocumentTemplate template = ExportTemplate.DocumentTemplate.builder("{{title}}")
        .subtitle("Prepared for {{client}}")
        .addSection(new ExportTemplate.SectionTemplate(
            null,
            "{{region.name}} (#{{$number}} / idx {{$index}})",
            null,
            null,
            null,
            "region.enabled",
            "regions",
            "region",
            List.of(
                ExportTemplate.BlockTemplate.when(
                    "!region.hideSummary",
                    ExportBlock.TextBlock.paragraph("Region: {{region.name}}")
                ),
                ExportTemplate.BlockTemplate.withItemsBinding(
                    ExportBlock.TextBlock.bullets(List.of()),
                    "region.highlights"
                ),
                ExportTemplate.BlockTemplate.withItemsBinding(
                    new ExportBlock.KpiRowBlock(List.of()),
                    "region.kpis"
                ),
                ExportTemplate.BlockTemplate.withRowsBinding(
                    new ExportBlock.TableBlock(
                        "Accounts",
                        List.of(ExportBlock.TableColumn.of("name", "Account", "left", "text")),
                        List.of(),
                        null
                    ),
                    "region.rows",
                    "region.totals"
                ),
                ExportTemplate.BlockTemplate.withSourceBinding(
                    new ExportBlock.ImageBlock(null, null, "image/png", 320, 180, "contain", "Regional Chart", null),
                    "region.chart"
                )
            )
        ))
        .build();

    Map<String, Object> data = Map.of(
        "title", "Regional Review",
        "client", "Acme Corp",
        "regions", List.of(
            Map.of(
                "name", "North America",
                "enabled", true,
                "hideSummary", false,
                "highlights", List.of("Beat target by 12%"),
                "kpis", List.of(Map.of("label", "Revenue", "value", "$2.4M", "tone", "positive")),
                "rows", List.of(Map.of("name", "Globex")),
                "totals", Map.of("name", "Total (1)"),
                "chart", Map.of("dataUrl", "data:image/png;base64,AAAA", "alt", "NA Chart")
            ),
            Map.of(
                "name", "Inactive Region",
                "enabled", false
            )
        )
    );

    ExportDocument doc = ExportTemplateRenderer.render(template, data);
    assertEquals("Regional Review", doc.title());
    assertEquals("Prepared for Acme Corp", doc.subtitle());
    assertEquals(1, doc.sections().size());

    ExportSection sec = doc.sections().get(0);
    assertEquals("North America (#1 / idx 0)", sec.title());
    assertEquals(5, sec.blocks().size());
    assertEquals("Region: North America", assertInstanceOf(ExportBlock.TextBlock.class, sec.blocks().get(0)).text());
    assertEquals(List.of("Beat target by 12%"), assertInstanceOf(ExportBlock.TextBlock.class, sec.blocks().get(1)).items());
    assertEquals("$2.4M", assertInstanceOf(ExportBlock.KpiRowBlock.class, sec.blocks().get(2)).items().get(0).value());

    var table = assertInstanceOf(ExportBlock.TableBlock.class, sec.blocks().get(3));
    assertEquals("Globex", table.rows().get(0).get("name"));
    assertEquals("Total (1)", table.totalsRow().get("name"));

    var img = assertInstanceOf(ExportBlock.ImageBlock.class, sec.blocks().get(4));
    assertEquals("data:image/png;base64,AAAA", img.dataUrl());
    assertEquals("NA Chart", img.alt());
  }

  @Test
  void rendersStructuredTemplateDirectlyFromJson() {
    String templateJson = """
        {
          "version": 1,
          "title": "{{reportTitle}}",
          "page": {
            "pdfSize": "letter",
            "orientation": "landscape",
            "headerText": "{{company}} Internal"
          },
          "sections": [
            {
              "title": "Executive Summary",
              "blocks": [
                {
                  "type": "kpiRow",
                  "items": [],
                  "itemsBinding": "kpis"
                },
                {
                  "type": "table",
                  "caption": "Revenue for {{quarter}}",
                  "columns": [
                    { "key": "segment", "label": "Segment", "align": "left", "format": "text" },
                    { "key": "amount", "label": "Amount", "align": "right", "format": "currency" }
                  ],
                  "rows": [],
                  "rowsBinding": "rows",
                  "totalsBinding": "totals"
                }
              ]
            }
          ]
        }
        """;

    Map<String, Object> data = Map.of(
        "reportTitle", "Q4 Revenue Packet",
        "company", "Pallattu",
        "quarter", "Q4 2026",
        "kpis", List.of(Map.of("label", "Total ARR", "value", "$8.4M", "delta", "+18%", "tone", "positive")),
        "rows", List.of(
            Map.of("segment", "Enterprise", "amount", 5400000),
            Map.of("segment", "Mid-Market", "amount", 3000000)
        ),
        "totals", Map.of("segment", "Total", "amount", 8400000)
    );

    ExportDocument rendered = ExportTemplateRenderer.renderFromJson(templateJson, data);
    assertEquals("Q4 Revenue Packet", rendered.title());
    assertEquals("Pallattu Internal", rendered.page().headerText());
    var tbl = assertInstanceOf(ExportBlock.TableBlock.class, rendered.sections().get(0).blocks().get(1));
    assertEquals("Revenue for Q4 2026", tbl.caption());
    assertEquals(2, tbl.rows().size());
    assertEquals(8400000, tbl.totalsRow().get("amount"));
  }
}
