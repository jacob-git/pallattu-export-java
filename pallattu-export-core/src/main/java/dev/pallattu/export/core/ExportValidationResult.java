package dev.pallattu.export.core;

import java.util.List;

public record ExportValidationResult(boolean valid, List<ExportValidationIssue> issues) {
  public ExportValidationResult {
    issues = issues == null ? List.of() : List.copyOf(issues);
  }
}
