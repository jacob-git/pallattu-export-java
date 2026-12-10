# Pallattu Export for Java

Multi-module Java library (JDK 17+) for generating `.pptx` presentations and `.pdf` documents cleanly inside JVM / Spring Boot services, batch jobs, and `@Scheduled` workers, sharing the exact `ExportDocument` v1 schema used by `@pallattu/export`.

## Modules & Independent Adoption

Adopt only the artifact you need:

| Module | Artifact (`groupId: dev.pallattu`) | Third-Party Runtime Dependencies | Purpose |
| :--- | :--- | :--- | :--- |
| `pallattu-export-core` | `dev.pallattu:pallattu-export-core` | Zero | `ExportDocument` v1 immutable Java records, builder, deterministic field-path validator, credential guard, and bundled `export-document.v1.schema.json` |
| `pallattu-pptx` | `dev.pallattu:pallattu-pptx` | Zero (depends only on `core`) | Direct ECMA-376 OpenXML `.pptx` generation and existing corporate `.pptx` template filling |
| `pallattu-pdf` | `dev.pallattu:pallattu-pdf` | Zero (depends only on `core`) | Direct ISO 32000 `.pdf` generation and `@page` print-ready HTML composition |
| `pallattu-pdf-to-pptx` | `dev.pallattu:pallattu-pdf-to-pptx` | Apache PDFBox (`org.apache.pdfbox:pdfbox`) | Optional conversion of uploaded external PDFs into visual or editable `.pptx` slides |

## Maven Coordinates

```xml
<!-- Core + PPTX only (zero third-party runtime dependencies) -->
<dependency>
  <groupId>dev.pallattu</groupId>
  <artifactId>pallattu-pptx</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>

<!-- Core + PDF only (zero third-party runtime dependencies) -->
<dependency>
  <groupId>dev.pallattu</groupId>
  <artifactId>pallattu-pdf</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>

<!-- Optional: external PDF-to-PPTX conversion (adds Apache PDFBox) -->
<dependency>
  <groupId>dev.pallattu</groupId>
  <artifactId>pallattu-pdf-to-pptx</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

## Quick Example (`ExportDocument` v1 Model)

```java
import dev.pallattu.export.core.*;
import java.util.List;
import java.util.Map;

ExportDocument doc = ExportDocument.builder("Quarterly Revenue Summary")
    .subtitle("Q4 Operating Review")
    .page(new ExportPageSettings("letter", "landscape", "16:9", null, true, true, null, "Confidential"))
    .sections(List.of(
        ExportSection.of("Executive Highlights", List.of(
            new ExportBlock.KpiRowBlock(List.of(
                new ExportBlock.KpiItem("Net Revenue", "$4.2M", "+14%", "positive"))),
            new ExportBlock.TableBlock(
                "Regional Breakdown",
                List.of(
                    ExportBlock.TableColumn.of("region", "Region", "left", "text"),
                    ExportBlock.TableColumn.of("revenue", "Revenue", "right", "currency")),
                List.of(Map.of("region", "North America", "revenue", 2400000)),
                null)))))
    .build();

ExportDocumentValidator.assertValid(doc);
```

## Build & Verify Locally

Uses the included Apache Maven Wrapper (requires JDK 17+):

```bash
./mvnw -B verify
```

See [BACKLOG.md](BACKLOG.md) for current implementation status (`J1` complete; `J2` through `J5` planned).

## License

MIT. See [LICENSE](LICENSE).
