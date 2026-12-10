package com.communitypulse.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import com.communitypulse.document.CommunityDocument;
import com.communitypulse.document.DocumentType;
import com.communitypulse.ingestion.AlgoliaSearchResponse.AlgoliaHit;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class DocumentMapperTest {

    private static final long CREATED = 1_700_000_000L;
    private final IngestionProperties properties = new IngestionProperties(7, 20, 30, 10, 40, 2000);
    private final DocumentMapper mapper = new DocumentMapper(new TextCleaner(properties), properties);

    @Test
    void mapsStoryPreservingSourceUrlAndTimestamp() {
        var hit = new AlgoliaHit("42", "Show HN: <b>Thing</b>", "https://example.com", "alice", 120,
                null, null, CREATED, null, null);

        CommunityDocument doc = mapper.toStory(hit).orElseThrow();

        assertThat(doc.type()).isEqualTo(DocumentType.STORY);
        assertThat(doc.title()).isEqualTo("Show HN: Thing");
        assertThat(doc.sourceUrl()).isEqualTo("https://news.ycombinator.com/item?id=42");
        assertThat(doc.externalUrl()).isEqualTo("https://example.com");
        assertThat(doc.createdAt()).isEqualTo(Instant.ofEpochSecond(CREATED));
        assertThat(doc.hnId()).isEqualTo(42);
    }

    @Test
    void storyWithoutTitleIsSkipped() {
        var hit = new AlgoliaHit("1", " ", null, "a", 50, null, null, CREATED, null, null);

        assertThat(mapper.toStory(hit)).isEmpty();
    }

    @Test
    void mapsCommentLinkedToItsStory() {
        String text = "<p>This is a sufficiently long comment about distributed systems design.";
        var hit = new AlgoliaHit("7", null, null, "bob", null, null, text, CREATED, 42L, 42L);

        CommunityDocument doc = mapper.toComment(hit, 42).orElseThrow();

        assertThat(doc.type()).isEqualTo(DocumentType.COMMENT);
        assertThat(doc.parentHnId()).isEqualTo(42L);
        assertThat(doc.body()).startsWith("This is a sufficiently long comment");
    }

    @Test
    void shortCommentIsSkipped() {
        var hit = new AlgoliaHit("7", null, null, "bob", null, null, "lol", CREATED, 42L, 42L);

        assertThat(mapper.toComment(hit, 42)).isEmpty();
    }

    @Test
    void identicalTextIgnoringCaseProducesSameHash() {
        String text = "A sufficiently long comment about distributed systems design trade-offs.";
        var first = new AlgoliaHit("7", null, null, "bob", null, null, text, CREATED, 42L, 42L);
        var second = new AlgoliaHit("8", null, null, "eve", null, null, text.toUpperCase(), CREATED, 42L, 42L);

        assertThat(mapper.toComment(first, 42).orElseThrow().contentHash())
                .isEqualTo(mapper.toComment(second, 42).orElseThrow().contentHash());
    }
}
