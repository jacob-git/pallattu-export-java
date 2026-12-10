package dev.pallattu.export.core;

public record ExportMargins(double top, double right, double bottom, double left) {
  public static ExportMargins uniform(double pts) {
    return new ExportMargins(pts, pts, pts, pts);
  }
}
