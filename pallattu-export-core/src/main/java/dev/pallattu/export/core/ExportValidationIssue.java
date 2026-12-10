package dev.pallattu.export.core;

public record ExportValidationIssue(String path, String code, String message) {}
