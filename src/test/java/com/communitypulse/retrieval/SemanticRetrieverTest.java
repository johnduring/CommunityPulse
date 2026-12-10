package com.communitypulse.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.communitypulse.config.AiAvailability;
import com.communitypulse.config.AiNotConfiguredException;
import com.communitypulse.config.AiProviderException;
import com.communitypulse.document.DocumentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

@ExtendWith(MockitoExtension.class)
class SemanticRetrieverTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final DateRange RANGE = new DateRange(NOW.minusSeconds(7 * 86_400), NOW);

    @Mock VectorStore store;
    @Mock DocumentRepository documents;

    private final RetrievalProperties properties = new RetrievalProperties(List.of("ai", "security"), 3, 4, 0.0);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private SemanticRetriever retriever() {
        return new SemanticRetriever(store, documents, properties, new AiAvailability("key"), clock);
    }

    @Test
    void appliesSevenDayRangeAsMetadataFilter() {
        when(store.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        retriever().search("kubernetes", RANGE, 5);

        var captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(store).similaritySearch(captor.capture());
        var b = new FilterExpressionBuilder();
        var expected = b.and(b.gte("created_at_epoch", RANGE.from().getEpochSecond()),
                b.lte("created_at_epoch", RANGE.to().getEpochSecond())).build();
        assertThat(captor.getValue().getFilterExpression()).isEqualTo(expected);
        assertThat(captor.getValue().getTopK()).isEqualTo(5);
        assertThat(captor.getValue().getQuery()).isEqualTo("kubernetes");
    }

    @Test
    void mapsMetadataToRetrievedDocumentWithSourceAndTimestamp() {
        UUID id = UUID.randomUUID();
        when(store.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(hit(id, 0.8)));

        RetrievedDocument result = retriever().search("q", RANGE, 5).getFirst();

        assertThat(result.id()).isEqualTo(id);
        assertThat(result.sourceUrl()).isEqualTo("https://news.ycombinator.com/item?id=1");
        assertThat(result.createdAt()).isEqualTo(Instant.ofEpochSecond(1_700_000_000L));
        assertThat(result.score()).isEqualTo(0.8);
    }

    @Test
    void diverseRetrievalInterleavesDeduplicatesCapsAndTracksUsage() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), d = UUID.randomUUID(), e = UUID.randomUUID();
        when(store.similaritySearch(argThat((SearchRequest r) -> r != null && "ai".equals(r.getQuery()))))
                .thenReturn(List.of(hit(a, 0.90), hit(b, 0.80), hit(c, 0.70)));
        when(store.similaritySearch(argThat((SearchRequest r) -> r != null && "security".equals(r.getQuery()))))
                .thenReturn(List.of(hit(d, 0.95), hit(a, 0.99), hit(e, 0.60)));

        List<RetrievedDocument> result = retriever().retrieveDiverse(RANGE);

        assertThat(result).extracting(RetrievedDocument::id).containsExactly(a, d, b, c);
        assertThat(result.getFirst().score()).isEqualTo(0.99);
        verify(documents).incrementRetrievalCount(List.of(a, d, b, c), NOW);
    }

    @Test
    void plainSearchDoesNotCountTowardsRetrievalFrequency() {
        when(store.similaritySearch(any(SearchRequest.class))).thenReturn(List.of(hit(UUID.randomUUID(), 0.5)));

        retriever().search("q", RANGE, 5);

        verify(documents, never()).incrementRetrievalCount(any(), any());
    }

    @Test
    void emptyDiverseRetrievalReturnsEmptyAndDoesNotFail() {
        when(store.similaritySearch(any(SearchRequest.class))).thenReturn(List.of());

        List<RetrievedDocument> result = retriever().retrieveDiverse(RANGE);

        assertThat(result).isEmpty();
        verify(documents).incrementRetrievalCount(List.of(), NOW);
    }

    @Test
    void wrapsVectorStoreFailuresAsAiProviderException() {
        when(store.similaritySearch(any(SearchRequest.class))).thenThrow(new RuntimeException("pgvector timeout"));

        assertThatThrownBy(() -> retriever().search("rust", RANGE, 5))
                .isInstanceOf(AiProviderException.class);
    }

    @Test
    void dateRangeAcceptsEqualBoundsAndRejectsInvertedBounds() {
        assertThat(new DateRange(NOW, NOW).from()).isEqualTo(NOW);
        assertThatThrownBy(() -> new DateRange(NOW, NOW.minusSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failsClearlyWhenNoApiKeyIsConfigured() {
        var unconfigured = new SemanticRetriever(store, documents, properties, new AiAvailability(""), clock);

        assertThatThrownBy(() -> unconfigured.search("q", RANGE, 5)).isInstanceOf(AiNotConfiguredException.class);
        verifyNoInteractions(store);
    }

    private static Document hit(UUID id, double score) {
        return Document.builder().id(id.toString()).text("Some discussion text")
                .metadata("hn_id", 1)
                .metadata("type", "STORY")
                .metadata("title", "Title")
                .metadata("source_url", "https://news.ycombinator.com/item?id=1")
                .metadata("created_at_epoch", 1_700_000_000)
                .score(score)
                .build();
    }
}
