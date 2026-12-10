package dev.pallattu.export.core;

import java.util.ArrayList;
import java.util.List;

public record ExportDocument(
    int version,
    String id,
    String title,
    String subtitle,
    String author,
    String createdAt,
    String locale,
    ExportTheme theme,
    ExportPageSettings page,
    List<ExportSection> sections,
    String speakerNotes
) {
  public static final int VERSION = 1;

  public ExportDocument {
    sections = sections == null ? List.of() : List.copyOf(sections);
  }

  public static Builder builder(String title) {
    return new Builder(title);
  }

  public static final class Builder {
    private int version = VERSION;
    private String id;
    private final String title;
    private String subtitle;
    private String author;
    private String createdAt;
    private String locale;
    private ExportTheme theme;
    private ExportPageSettings page;
    private final List<ExportSection> sections = new ArrayList<>();
    private String speakerNotes;

    private Builder(String title) {
      this.title = title;
    }

    public Builder version(int version) { this.version = version; return this; }
    public Builder id(String id) { this.id = id; return this; }
    public Builder subtitle(String subtitle) { this.subtitle = subtitle; return this; }
    public Builder author(String author) { this.author = author; return this; }
    public Builder createdAt(String createdAt) { this.createdAt = createdAt; return this; }
    public Builder locale(String locale) { this.locale = locale; return this; }
    public Builder theme(ExportTheme theme) { this.theme = theme; return this; }
    public Builder page(ExportPageSettings page) { this.page = page; return this; }
    public Builder addSection(ExportSection section) { this.sections.add(section); return this; }
    public Builder sections(List<ExportSection> sections) {
      this.sections.clear();
      this.sections.addAll(sections);
      return this;
    }
    public Builder speakerNotes(String speakerNotes) { this.speakerNotes = speakerNotes; return this; }

    public ExportDocument build() {
      return new ExportDocument(
          version, id, title, subtitle, author, createdAt, locale, theme, page, sections, speakerNotes
      );
    }
  }
}
