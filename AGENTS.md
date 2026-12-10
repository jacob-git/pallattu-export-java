# AGENTS.md

Architectural boundaries, dependency constraints, and workflow rules for `pallattu-export-java`.

## Module Boundaries & Dependency Policy

- **Zero third-party runtime dependencies in core products:** `pallattu-export-core`, `pallattu-pptx`, and `pallattu-pdf` must keep zero third-party runtime dependencies (standard JDK 17+ APIs only: `java.util.zip`, `java.nio.charset`, `java.time`, `javax.xml` / pure builders).
- **One-way internal dependencies:**
  - `pallattu-export-core`: zero internal dependencies.
  - `pallattu-pptx`: depends only on `pallattu-export-core`.
  - `pallattu-pdf`: depends only on `pallattu-export-core`.
  - `pallattu-pdf-to-pptx`: depends on `pallattu-pptx` and `org.apache.pdfbox:pdfbox`. Never leak PDFBox into `core`, `pptx`, or `pdf`.
- **Schema parity with `@pallattu/export`:** Keep `ExportDocument` v1 Java records, validation codes, and `pallattu-export-core/src/main/resources/schemas/export-document.v1.schema.json` synchronized with `@pallattu/export`.
- **Framework isolation:** Spring Boot integration (`@Configuration`, auto-wiring, starter POM) belongs in a dedicated optional starter module (`J5`), never in `core`, `pptx`, or `pdf`.

## Java Standards

- Target Java 17 (`maven.compiler.release = 17`). Prefer immutable Java records, sealed interfaces, and defensive unmodifiable list/map copies.
- Never silently swallow exceptions. Surface validation errors via `ExportValidationException` with explicit field paths (`sections[0].blocks[1]`), and protect binary readers/writers against credential leakage and oversized inputs.

## Verification

Run `./mvnw -B verify` before committing changes and update `BACKLOG.md` and `README.md` as milestones ship. Keep all prose, comments, and commit messages plain and concise without em dashes.
