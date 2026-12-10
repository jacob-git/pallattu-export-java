package dev.pallattu.export.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure-JDK JSON serializer and parser for {@link ExportDocument} v1 and {@link ExportTemplate.DocumentTemplate}.
 */
public final class ExportDocumentJson {
  private ExportDocumentJson() {}

  public record SerializeOptions(boolean pretty, boolean encodeBinaryMedia, boolean checkCredentials) {
    public static SerializeOptions defaults() {
      return new SerializeOptions(false, true, true);
    }

    public static SerializeOptions prettyDefaults() {
      return new SerializeOptions(true, true, true);
    }
  }

  public record ParseOptions(boolean checkCredentials) {
    public static ParseOptions defaults() {
      return new ParseOptions(true);
    }
  }

  public record ParseResult(boolean valid, ExportDocument document, List<ExportValidationIssue> issues) {
    public ParseResult {
      issues = issues == null ? List.of() : List.copyOf(issues);
    }
  }

  public static String serialize(ExportDocument doc) {
    return serialize(doc, SerializeOptions.defaults());
  }

  public static String serialize(ExportDocument doc, SerializeOptions options) {
    SerializeOptions opts = options == null ? SerializeOptions.defaults() : options;
    ExportValidationResult validation = ExportDocumentValidator.validate(doc, opts.checkCredentials());
    if (!validation.valid()) {
      throw new ExportValidationException(validation.issues());
    }
    return SimpleJson.stringify(ExportJsonWriter.toJsonMap(doc, opts), opts.pretty());
  }

  public static ParseResult parse(String json) {
    return parse(json, ParseOptions.defaults());
  }

  public static ParseResult parse(String json, ParseOptions options) {
    ParseOptions opts = options == null ? ParseOptions.defaults() : options;
    Object raw;
    try {
      raw = SimpleJson.parse(json);
    } catch (SimpleJson.JsonParseException ex) {
      return new ParseResult(false, null, List.of(new ExportValidationIssue("$", "INVALID_JSON", ex.getMessage())));
    }
    if (!(raw instanceof Map<?, ?> root)) {
      return new ParseResult(false, null, List.of(
          new ExportValidationIssue("$", "INVALID_TYPE", "Root JSON value must be an object.")));
    }

    List<ExportValidationIssue> issues = new ArrayList<>();
    ExportDocument doc = ExportJsonReader.readDocument(root, issues);
    ExportValidationResult val = ExportDocumentValidator.validate(doc, opts.checkCredentials());
    Set<String> seen = new HashSet<>();
    for (ExportValidationIssue issue : issues) {
      seen.add(issue.path() + "|" + issue.code());
    }
    for (ExportValidationIssue issue : val.issues()) {
      if (seen.add(issue.path() + "|" + issue.code())) {
        issues.add(issue);
      }
    }
    return new ParseResult(issues.isEmpty(), issues.isEmpty() ? doc : null, issues);
  }

  public static ExportDocument parseOrThrow(String json) {
    return parseOrThrow(json, ParseOptions.defaults());
  }

  public static ExportDocument parseOrThrow(String json, ParseOptions options) {
    ParseResult result = parse(json, options);
    if (!result.valid()) {
      throw new ExportValidationException(result.issues());
    }
    return result.document();
  }

  public static ExportTemplate.DocumentTemplate parseTemplate(String json) {
    Object raw;
    try {
      raw = SimpleJson.parse(json);
    } catch (SimpleJson.JsonParseException ex) {
      throw new ExportValidationException(List.of(new ExportValidationIssue("$", "INVALID_JSON", ex.getMessage())));
    }
    if (!(raw instanceof Map<?, ?> root)) {
      throw new ExportValidationException(List.of(
          new ExportValidationIssue("$", "INVALID_TYPE", "Template root JSON value must be an object.")));
    }
    List<ExportValidationIssue> issues = new ArrayList<>();
    ExportTemplate.DocumentTemplate template = ExportJsonReader.readDocumentTemplate(root, issues);
    if (!issues.isEmpty()) {
      throw new ExportValidationException(issues);
    }
    return template;
  }
}
