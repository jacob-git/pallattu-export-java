package dev.pallattu.export.core;

import java.util.List;
import java.util.stream.Collectors;

public final class ExportValidationException extends IllegalArgumentException {
  private final List<ExportValidationIssue> issues;

  public ExportValidationException(List<ExportValidationIssue> issues) {
    super("Invalid ExportDocument: " + formatSummary(issues));
    this.issues = List.copyOf(issues);
  }

  public List<ExportValidationIssue> issues() {
    return issues;
  }

  private static String formatSummary(List<ExportValidationIssue> issues) {
    return issues.stream()
        .map(i -> "[" + i.code() + "] " + i.path() + ": " + i.message())
        .collect(Collectors.joining("; "));
  }
}
