package com.communitypulse.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextCleanerTest {

    private final TextCleaner cleaner = new TextCleaner(new IngestionProperties(7, 20, 30, 10, 40, 50));

    @Test
    void stripsTagsDecodesEntitiesAndCollapsesWhitespace() {
        String html = "Hello<p>it&#x27;s  <i>great</i>&#x2F;fine<br>  &quot;really&quot;";

        assertThat(cleaner.clean(html)).isEqualTo("Hello it's great/fine \"really\"");
    }

    @Test
    void escapedMarkupStaysInertText() {
        assertThat(cleaner.clean("&lt;script&gt;alert(1)&lt;/script&gt;")).isEqualTo("<script>alert(1)</script>");
    }

    @Test
    void removesNulAndControlCharacters() {
        assertThat(cleaner.clean("a\u0000b\u0007c")).isEqualTo("abc");
    }

    @Test
    void truncatesWithoutSplittingSurrogatePairs() {
        String cleaned = cleaner.clean("😀".repeat(80));

        assertThat(cleaned.codePointCount(0, cleaned.length())).isEqualTo(50);
        assertThat(cleaned).doesNotContain("\uFFFD");
    }

    @Test
    void nullBecomesEmpty() {
        assertThat(cleaner.clean(null)).isEmpty();
    }
}
