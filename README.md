# Pallattu Export for Java

Multi-module Java library (JDK 17+) for generating `.pptx` presentations and `.pdf` documents cleanly inside JVM / Spring Boot services, batch jobs, and `@Scheduled` workers, sharing the exact `ExportDocument` v1 schema used by `@pallattu/export`.

## Modules & Independent Adoption

Adopt only the artifact you need:

| Module | Artifact (`groupId: dev.pallattu`) | Third-Party Runtime Dependencies | Purpose |
| :--- | :--- | :--- | :--- |
| `pallattu-export-core` | `dev.pallattu:pallattu-export-core` | Zero | `ExportDocument` v1 immutable Java records, builder, validator, credential guard, `ExportDocumentJson`, `ExportTemplateRenderer`, and bundled `export-document.v1.schema.json` |
| `pallattu-pptx` | `dev.pallattu:pallattu-pptx` | Zero (depends only on `core`) | Direct ECMA-376 OpenXML `.pptx` generation and existing corporate `.pptx` template filling |
| `pallattu-pdf` | `dev.pallattu:pallattu-pdf` | Zero (depends only on `core`) | Direct ISO 32000 `.pdf` generation and `@page` print-ready HTML composition |

## Maven & Gradle Coordinates

Artifacts (`0.1.0`) are published to [GitHub Packages](https://github.com/jacob-git/pallattu-export-java/packages) and attached to [GitHub Releases](https://github.com/jacob-git/pallattu-export-java/releases), and work natively in both Maven and Gradle (`mavenLocal()` also works after `./mvnw -B install`). Maven Central publishing profile (`-Prelease,central`) is configured in `pom.xml`.

### Maven (`pom.xml`)

```xml
<repositories>
  <repository>
    <id>github</id>
    <url>https://maven.pkg.github.com/jacob-git/pallattu-export-java</url>
  </repository>
</repositories>

<!-- Core + PPTX only (zero third-party runtime dependencies) -->
<dependency>
  <groupId>dev.pallattu</groupId>
  <artifactId>pallattu-pptx</artifactId>
  <version>0.1.0</version>
</dependency>

<!-- Core + PDF only (zero third-party runtime dependencies) -->
<dependency>
  <groupId>dev.pallattu</groupId>
  <artifactId>pallattu-pdf</artifactId>
  <version>0.1.0</version>
</dependency>
```

### Gradle Kotlin DSL (`build.gradle.kts`)

```kotlin
repositories {
  mavenCentral()
  maven {
    url = uri("https://maven.pkg.github.com/jacob-git/pallattu-export-java")
  }
  // mavenLocal() // Uncomment when testing local ./mvnw install builds
}

dependencies {
  implementation("dev.pallattu:pallattu-pptx:0.1.0")
  implementation("dev.pallattu:pallattu-pdf:0.1.0")
}
```

### Gradle Groovy DSL (`build.gradle`)

```groovy
repositories {
  mavenCentral()
  maven {
    url = uri('https://maven.pkg.github.com/jacob-git/pallattu-export-java')
  }
  // mavenLocal() // Uncomment when testing local ./mvnw install builds
}

dependencies {
  implementation 'dev.pallattu:pallattu-pptx:0.1.0'
  implementation 'dev.pallattu:pallattu-pdf:0.1.0'
}
```

## Quick Example (`ExportDocument` v1 Model)

```java
import dev.pallattu.export.core.*;
import dev.pallattu.export.pdf.*;
import dev.pallattu.export.pptx.*;
import java.nio.file.Files;
import java.nio.file.Path;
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

ExportArtifact pptx = PptxExporter.export(doc);
ExportArtifact pdf = PdfExporter.export(doc);
String printHtml = PdfExporter.buildPrintHtml(doc);
Files.write(Path.of(pptx.fileName()), pptx.bytes());
Files.write(Path.of(pdf.fileName()), pdf.bytes());

// Or inspect & fill an existing corporate .pptx template
byte[] templateBytes = Files.readAllBytes(Path.of("company-template.pptx"));
var info = PptxTemplateFiller.inspect(templateBytes);
ExportArtifact filled = PptxTemplateFiller.fill(templateBytes, new PptxTemplateFiller.FillOptions(
    Map.of("client", Map.of("name", "Northwind Traders")),
    null, null, null, null,
    List.of(new PptxTemplateFiller.AppendSlide(
        ExportSection.of("Next Steps", List.of(ExportBlock.TextBlock.bullets(List.of("Approve Q1 budget")))),
        null, null
    )),
    "empty", null, "Northwind Q4 Deck", "Analytics Team", "northwind-q4.pptx", null
));
```

## JSON Contract & Structured Templates

Parse JSON produced by `@pallattu/export` on the frontend (or stored in a database) without any third-party JSON library, or render reusable JSON templates with `{{placeholders}}`, `when`, `repeatFor`, and `rowsBinding`:

```java
// 1. Parse and validate ExportDocument v1 JSON from a client request
ExportDocument parsed = ExportDocumentJson.parseOrThrow(requestBodyJson);
ExportArtifact pdfFromJson = PdfExporter.export(parsed);

// 2. Render a stored JSON template with runtime report data
ExportDocument rendered = ExportTemplateRenderer.renderFromJson(templateJson, Map.of(
    "reportTitle", "Weekly Operating Digest",
    "rows", queryWeeklyMetrics()
));
ExportArtifact weeklyPptx = PptxExporter.export(rendered);
```

## Spring Boot Integration Examples

Because every module is pure JDK 17+ with zero third-party runtime dependencies, you can drop `pallattu-pdf` or `pallattu-pptx` directly into a Spring Boot application without dependency conflicts.

### REST Download Endpoint

```java
@RestController
@RequestMapping("/api/exports")
public class ReportExportController {

  @PostMapping("/pdf")
  public ResponseEntity<byte[]> exportPdf(@RequestBody String exportDocumentJson) {
    ExportDocument doc = ExportDocumentJson.parseOrThrow(exportDocumentJson);
    ExportArtifact pdf = PdfExporter.export(doc);
    return ResponseEntity.ok()
        .contentType(MediaType.APPLICATION_PDF)
        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + pdf.fileName() + "\"")
        .body(pdf.bytes());
  }
}
```

### Scheduled Batch Report Job (`@Scheduled`)

```java
@Component
public class WeeklyReportScheduler {

  @Scheduled(cron = "0 0 6 * * MON")
  public void generateMondayExecutivePack() throws IOException {
    ExportDocument doc = ExportTemplateRenderer.renderFromJson(loadTemplate(), loadWeeklyData());
    ExportArtifact pdf = PdfExporter.export(doc);
    ExportArtifact pptx = PptxExporter.export(doc);
    deliverReports(pdf, pptx);
  }
}
```

## API Documentation (Javadoc)

Aggregated Javadocs across all modules are published to [https://jacob-git.github.io/pallattu-export-java/](https://jacob-git.github.io/pallattu-export-java/).

To generate aggregated Javadocs locally under `target/reports/apidocs/`:

```bash
./mvnw -B compile javadoc:aggregate
```

## Build & Verify Locally

Uses the included Apache Maven Wrapper (requires JDK 17+):

```bash
./mvnw -B verify
./mvnw -B -Prelease verify
```

See [BACKLOG.md](BACKLOG.md) for current implementation status (`J1` through `J4` complete).

## License

MIT. See [LICENSE](LICENSE).
