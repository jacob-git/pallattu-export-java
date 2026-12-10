package dev.pallattu.export.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class ExportDocumentValidator {
  private static final Pattern BEARER_PATTERN = Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._-]{8,}");
  private static final Pattern URL_CRED_PATTERN = Pattern.compile("https?://[^/\\s:@]+:[^/\\s@]+@");
  private static final Set<String> FORBIDDEN_KEY_FRAGMENTS = Set.of(
      "apikey", "api_key", "authorization", "password", "secret", "privatekey", "cookie", "access_token"
  );

  private ExportDocumentValidator() {}

  public static ExportValidationResult validate(ExportDocument doc) {
    return validate(doc, true);
  }

  public static ExportValidationResult validate(ExportDocument doc, boolean checkCredentials) {
    List<ExportValidationIssue> issues = new ArrayList<>();
    if (doc == null) {
      issues.add(new ExportValidationIssue("document", "MISSING_FIELD", "ExportDocument must not be null."));
      return new ExportValidationResult(false, issues);
    }

    if (doc.version() != ExportDocument.VERSION) {
      issues.add(new ExportValidationIssue(
          "version", "UNSUPPORTED_VERSION", "Expected version " + ExportDocument.VERSION + "."
      ));
    }

    if (isBlank(doc.title())) {
      issues.add(new ExportValidationIssue("title", "MISSING_FIELD", "title must be a non-blank string."));
    } else if (checkCredentials) {
      checkSecretString("title", doc.title(), issues);
    }

    if (checkCredentials) {
      checkSecretString("subtitle", doc.subtitle(), issues);
      checkSecretString("speakerNotes", doc.speakerNotes(), issues);
    }

    if (doc.sections().isEmpty()) {
      issues.add(new ExportValidationIssue("sections", "EMPTY_SECTIONS", "sections must contain at least one section."));
    } else {
      for (int s = 0; s < doc.sections().size(); s++) {
        validateSection(doc.sections().get(s), "sections[" + s + "]", checkCredentials, issues);
      }
    }

    return new ExportValidationResult(issues.isEmpty(), issues);
  }

  public static ExportDocument assertValid(ExportDocument doc) {
    ExportValidationResult result = validate(doc);
    if (!result.valid()) {
      throw new ExportValidationException(result.issues());
    }
    return doc;
  }

  private static void validateSection(
      ExportSection sec,
      String basePath,
      boolean checkCredentials,
      List<ExportValidationIssue> issues
  ) {
    if (checkCredentials) {
      checkSecretString(basePath + ".title", sec.title(), issues);
      checkSecretString(basePath + ".subtitle", sec.subtitle(), issues);
      checkSecretString(basePath + ".speakerNotes", sec.speakerNotes(), issues);
    }
    for (int b = 0; b < sec.blocks().size(); b++) {
      validateBlock(sec.blocks().get(b), basePath + ".blocks[" + b + "]", checkCredentials, issues);
    }
  }

  private static void validateBlock(
      ExportBlock block,
      String path,
      boolean checkCredentials,
      List<ExportValidationIssue> issues
  ) {
    if (block == null) {
      issues.add(new ExportValidationIssue(path, "MISSING_FIELD", "Block must not be null."));
      return;
    }

    if (block instanceof ExportBlock.HeadingBlock h) {
      if (h.level() < 1 || h.level() > 3) {
        issues.add(new ExportValidationIssue(path + ".level", "INVALID_VALUE", "Heading level must be 1, 2, or 3."));
      }
      if (checkCredentials) checkSecretString(path + ".text", h.text(), issues);
    } else if (block instanceof ExportBlock.TextBlock t) {
      if (checkCredentials) checkSecretString(path + ".text", t.text(), issues);
    } else if (block instanceof ExportBlock.KpiRowBlock k) {
      if (k.items().isEmpty()) {
        issues.add(new ExportValidationIssue(path + ".items", "MISSING_FIELD", "kpiRow must include at least one item."));
      }
    } else if (block instanceof ExportBlock.TableBlock tbl) {
      if (tbl.columns().isEmpty()) {
        issues.add(new ExportValidationIssue(path + ".columns", "MISSING_FIELD", "table must include at least one column."));
      } else {
        Set<String> keys = new HashSet<>();
        for (int c = 0; c < tbl.columns().size(); c++) {
          var col = tbl.columns().get(c);
          if (isBlank(col.key())) {
            issues.add(new ExportValidationIssue(path + ".columns[" + c + "].key", "MISSING_FIELD", "Column key must not be blank."));
          } else if (!keys.add(col.key())) {
            issues.add(new ExportValidationIssue(path + ".columns[" + c + "].key", "DUPLICATE_COLUMN_KEY", "Duplicate column key: " + col.key()));
          }
        }
      }
      if (checkCredentials) {
        for (int r = 0; r < tbl.rows().size(); r++) {
          checkSecretMap(path + ".rows[" + r + "]", tbl.rows().get(r), issues);
        }
      }
    } else if (block instanceof ExportBlock.ImageBlock img) {
      if (isBlank(img.alt())) {
        issues.add(new ExportValidationIssue(path + ".alt", "MISSING_FIELD", "image block requires non-blank alt text."));
      }
      if (checkCredentials) checkSecretString(path + ".dataUrl", img.dataUrl(), issues);
    } else if (block instanceof ExportBlock.SvgBlock svg) {
      if (isBlank(svg.markup())) {
        issues.add(new ExportValidationIssue(path + ".markup", "MISSING_FIELD", "svg block requires non-blank markup."));
      }
      if (isBlank(svg.alt())) {
        issues.add(new ExportValidationIssue(path + ".alt", "MISSING_FIELD", "svg block requires non-blank alt text."));
      }
    }
  }

  private static void checkSecretMap(String path, Map<String, Object> row, List<ExportValidationIssue> issues) {
    for (var entry : row.entrySet()) {
      String normalizedKey = entry.getKey() == null ? "" : entry.getKey().toLowerCase().replace("-", "_");
      if (FORBIDDEN_KEY_FRAGMENTS.contains(normalizedKey)) {
        issues.add(new ExportValidationIssue(path + "." + entry.getKey(), "CREDENTIALS_FORBIDDEN", "Credential-like key is forbidden."));
      }
      if (entry.getValue() instanceof String s) {
        checkSecretString(path + "." + entry.getKey(), s, issues);
      }
    }
  }

  private static void checkSecretString(String path, String value, List<ExportValidationIssue> issues) {
    if (value == null || value.isEmpty()) return;
    if (BEARER_PATTERN.matcher(value).find() || URL_CRED_PATTERN.matcher(value).find()) {
      issues.add(new ExportValidationIssue(path, "CREDENTIALS_FORBIDDEN", "Credentials must not be embedded in ExportDocument."));
    }
  }

  private static boolean isBlank(String value) {
    return value == null || value.trim().isEmpty();
  }
}
