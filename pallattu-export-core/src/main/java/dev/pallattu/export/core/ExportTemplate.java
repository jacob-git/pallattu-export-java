package dev.pallattu.export.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Structured report template definitions supporting placeholders, conditionals,
 * repeating sections, and collection bindings for {@link ExportTemplateRenderer}.
 */
public final class ExportTemplate {
  private ExportTemplate() {}

  public record DocumentTemplate(
      Integer version,
      String id,
      String title,
      String subtitle,
      String author,
      String createdAt,
      String locale,
      ExportTheme theme,
      ExportPageSettings page,
      List<SectionTemplate> sections,
      String speakerNotes
  ) {
    public DocumentTemplate {
      sections = sections == null ? List.of() : List.copyOf(sections);
    }

    public static Builder builder(String title) {
      return new Builder(title);
    }

    public static final class Builder {
      private Integer version = ExportDocument.VERSION;
      private String id;
      private final String title;
      private String subtitle;
      private String author;
      private String createdAt;
      private String locale;
      private ExportTheme theme;
      private ExportPageSettings page;
      private final List<SectionTemplate> sections = new ArrayList<>();
      private String speakerNotes;

      private Builder(String title) {
        this.title = title;
      }

      public Builder version(Integer version) { this.version = version; return this; }
      public Builder id(String id) { this.id = id; return this; }
      public Builder subtitle(String subtitle) { this.subtitle = subtitle; return this; }
      public Builder author(String author) { this.author = author; return this; }
      public Builder createdAt(String createdAt) { this.createdAt = createdAt; return this; }
      public Builder locale(String locale) { this.locale = locale; return this; }
      public Builder theme(ExportTheme theme) { this.theme = theme; return this; }
      public Builder page(ExportPageSettings page) { this.page = page; return this; }
      public Builder addSection(SectionTemplate section) { this.sections.add(section); return this; }
      public Builder sections(List<SectionTemplate> sections) {
        this.sections.clear();
        if (sections != null) {
          this.sections.addAll(sections);
        }
        return this;
      }
      public Builder speakerNotes(String speakerNotes) { this.speakerNotes = speakerNotes; return this; }

      public DocumentTemplate build() {
        return new DocumentTemplate(
            version, id, title, subtitle, author, createdAt, locale, theme, page, sections, speakerNotes
        );
      }
    }
  }

  public record SectionTemplate(
      String id,
      String title,
      String subtitle,
      Boolean pageBreakBefore,
      String speakerNotes,
      String when,
      String repeatFor,
      String itemAs,
      List<BlockTemplate> blocks
  ) {
    public SectionTemplate {
      blocks = blocks == null ? List.of() : List.copyOf(blocks);
    }

    public static SectionTemplate of(String title, List<BlockTemplate> blocks) {
      return new SectionTemplate(null, title, null, null, null, null, null, null, blocks);
    }

    public static SectionTemplate repeating(
        String title,
        String repeatFor,
        String itemAs,
        List<BlockTemplate> blocks
    ) {
      return new SectionTemplate(null, title, null, null, null, null, repeatFor, itemAs, blocks);
    }
  }

  public record BlockTemplate(
      ExportBlock block,
      String when,
      String rowsBinding,
      String totalsBinding,
      String itemsBinding,
      String sourceBinding
  ) {
    public static BlockTemplate of(ExportBlock block) {
      return new BlockTemplate(block, null, null, null, null, null);
    }

    public static BlockTemplate when(String when, ExportBlock block) {
      return new BlockTemplate(block, when, null, null, null, null);
    }

    public static BlockTemplate withRowsBinding(
        ExportBlock.TableBlock table,
        String rowsBinding,
        String totalsBinding
    ) {
      return new BlockTemplate(table, null, rowsBinding, totalsBinding, null, null);
    }

    public static BlockTemplate withItemsBinding(ExportBlock block, String itemsBinding) {
      return new BlockTemplate(block, null, null, null, itemsBinding, null);
    }

    public static BlockTemplate withSourceBinding(
        ExportBlock.ImageBlock image,
        String sourceBinding
    ) {
      return new BlockTemplate(image, null, null, null, null, sourceBinding);
    }
  }
}
