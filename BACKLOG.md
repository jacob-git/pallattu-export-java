# Pallattu Export for Java Roadmap

Multi-module Java companion to `@pallattu/export`, sharing the `ExportDocument` v1 schema across JVM and Spring Boot backends.

- [x] **J1: Core `ExportDocument` v1 model, validator & schema parity (`pallattu-export-core`)**
  - Zero-dependency Java 17 immutable records (`ExportDocument`, `ExportSection`, `ExportTheme`, `ExportPageSettings`, `ExportMargins`, `ExportArtifact`) and sealed `ExportBlock` union covering all 9 block types (`HeadingBlock`, `TextBlock`, `KpiRowBlock`, `TableBlock`, `ImageBlock`, `SvgBlock`, `PageBreakBlock`, `SlideBreakBlock`, `SpeakerNotesBlock`).
  - Implemented `ExportDocumentValidator` with deterministic field paths, duplicate column key checks, and credential scanning (`Bearer` tokens, `user:pass@` URLs), plus classpath-bundled `schemas/export-document.v1.schema.json`.
  - Scaffolded `pallattu-pptx`, `pallattu-pdf`, and `pallattu-pdf-to-pptx` modules, Apache Maven Wrapper (`./mvnw`), and GitHub Actions CI matrix (Java 17 & 21); verified with `./mvnw -B verify` across all 4 modules.
- [x] **J2: Zero-dependency `.pptx` writer & existing corporate `.pptx` template filling (`pallattu-pptx`)**
  - Implemented pure-JDK `java.util.zip` + PresentationML writer (`PptxExporter.export(doc, options)`, `PptxShapes`, `PptxPackageXml`, `XmlSupport`, `PptxZipSupport`) alongside shared `ExportResolvedTheme`, `ExportValueFormatter`, and `ExportMediaSupport` in `pallattu-export-core`, supporting cover slides, 16:9 & 4:3, light/dark themes, KPI cards, native paginated `<a:tbl>` tables with repeated headers and totals rows, embedded PNG/JPEG charts (including full-slide fitting for untitled solo images), SVG placeholders, XML 1.0 control-char sanitization, and speaker notes.
  - Implemented `PptxTemplateFiller` (`inspect` and `fill`) for uploaded `.pptx` decks: split XML `<a:r>` run `{{token}}` replacement preserving character formatting, `<a:tbl>` row expansion, `<p:pic>` image swapping, slide cloning/removal (stripping `notesSlide` links on clones), and appending/inserting branded slides linked to the template's `slideLayout`.
  - Verified across all 4 modules via `./mvnw -B verify` (`ExportMediaAndFormatTest`, `ExportDocumentValidatorTest`, `PptxExporterTest`, `PptxTemplateFillerTest`, `PdfExporterTest`, `PdfToPptxConverterTest`).
- [x] **J3: Zero-dependency ISO 32000 `.pdf` writer & print HTML composer (`pallattu-pdf`)**
  - Implemented pure-JDK ISO 32000-1 PDF 1.4 writer (`PdfExporter`, `PdfCore`) supporting Letter/A4, portrait/landscape, light/dark themes, KPI cards, multi-page tables with repeated headers and totals rows, `/Outlines` section bookmarks, WinAnsi escaping, running headers/footers (`Page X of Y`), JPEG `/DCTDecode`, RGB/Indexed PNG `/FlateDecode`, and synchronous RGBA/GrayAlpha PNG `Inflater` decoding into `/SMask` soft masks.
  - Implemented accessible HTML5 `@page` composer (`PrintHtmlComposer` via `PdfExporter.buildPrintHtml()`) with `print-color-adjust: exact`, `<thead>` repetition, `<tfoot>` totals, and SVG `<script>`/`on*`/`javascript:` sanitization.
  - Verified across all modules via `./mvnw -B verify` (`PdfExporterTest`: exact `xref`/`startxref` byte-offset validation, `/Outlines`, RGBA `/SMask`, JPEG `/DCTDecode`, and Print HTML sanitization).
- [ ] **J4: PDFBox-powered PDF-to-PPTX conversion (`pallattu-pdf-to-pptx`)**
  - Implement `PdfToPptxConverter` using Apache PDFBox 3 in both `VISUAL` mode (high-DPI page images + speaker notes) and `EDITABLE` mode (text coordinates via `PDFTextStripper`, font sizes, tables, and scanned-page fallback) with `%PDF-` / size / page cap enforcement.
- [ ] **J5: Structured templates, JSON serialization, Spring Boot starter & Maven Central publishing**
  - Implement `ExportTemplateRenderer` (`{{placeholders}}`, `when`, `repeatFor`), lightweight Jackson / JSON binding module, optional `pallattu-export-spring-boot-starter`, and Maven Central release workflow.
