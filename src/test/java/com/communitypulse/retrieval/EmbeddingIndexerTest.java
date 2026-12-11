package com.communitypulse.retrieval;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.communitypulse.config.AiAvailability;
import com.communitypulse.document.CommunityDocument;
import com.communitypulse.document.DocumentRepository;
import com.communitypulse.document.DocumentType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;

@ExtendWith(MockitoExtension.class)
class EmbeddingIndexerTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

    @Mock VectorStore store;
    @Mock DocumentRepository documents;

    private final IndexingProperties properties = new IndexingProperties(2, 5, 100);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private EmbeddingIndexer indexer(String apiKey) {
        return new EmbeddingIndexer(store, documents, properties, new AiAvailability(apiKey), Runnable::run, clock);
    }

    @Test
    void indexesBatchesAndMarksDocumentsIndexed() {
        var docs = List.of(doc(1), doc(2), doc(3));
        when(documents.findIndexable(5, 100)).thenReturn(docs);

        IndexingResult result = indexer("key").indexPending();

        assertThat(result.indexed()).isEqualTo(3);
        assertThat(result.failed()).isZero();
        verify(documents).markIndexed(List.of(docs.get(0).id(), docs.get(1).id()), NOW);
        verify(documents).markIndexed(List.of(docs.get(2).id()), NOW);
    }

    @Test
    void vectorDocumentsCarrySourceUrlTimestampAndId() {
        var document = doc(7);
        when(documents.findIndexable(5, 100)).thenReturn(List.of(document));

        indexer("key").indexPending();

        verify(store).add(org.mockito.ArgumentMatchers.<List<Document>>argThat(added -> {
            Document vector = added.getFirst();
            return vector.getId().equals(document.id().toString())
                    && vector.getMetadata().get("source_url").equals(document.sourceUrl())
                    && vector.getMetadata().get("created_at_epoch").equals(document.createdAt().getEpochSecond());
        }));
    }

    @Test
    void poisonDocumentIsMarkedFailedWhileItsBatchMatesAreIndexed() {
        var good = doc(1);
        var poison = doc(2);
        when(documents.findIndexable(5, 100)).thenReturn(List.of(good, poison));
        lenient().doThrow(new IllegalStateException("embedding rejected")).when(store).add(
                org.mockito.ArgumentMatchers.<List<Document>>argThat(
                        l -> l != null && l.stream().anyMatch(d -> d.getId().equals(poison.id().toString()))));

        IndexingResult result = indexer("key").indexPending();

        assertThat(result.indexed()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        verify(documents).markFailed(poison.id(), "embedding rejected");
        verify(documents).markIndexed(List.of(good.id()), NOW);
    }

    @Test
    void stopsThePassWhenAnEntireBatchFails() {
        var docs = List.of(doc(1), doc(2), doc(3), doc(4));
        when(documents.findIndexable(5, 100)).thenReturn(docs);
        doThrow(new IllegalStateException("401")).when(store).add(anyList());

        IndexingResult result = indexer("key").indexPending();

        assertThat(result.indexed()).isZero();
        assertThat(result.failed()).isEqualTo(2);
        verify(documents, never()).markFailed(eq(docs.get(2).id()), any());
        verify(documents, never()).markIndexed(anyCollection(), any());
    }

    @Test
    void contextualizesCommentEmbeddingsWithParentStoryTitle() {
        var comment = new CommunityDocument(UUID.randomUUID(), 20, DocumentType.COMMENT, 10L, null,
                "HNSW recall improves with higher ef_search.", "bob",
                "https://news.ycombinator.com/item?id=20", null, null,
                Instant.parse("2026-12-09T11:00:00Z"), "hash-comment");
        when(documents.findIndexable(5, 100)).thenReturn(List.of(comment));
        when(documents.findTitlesByHnIds(java.util.Set.of(10L))).thenReturn(java.util.Map.of(10L, "Pgvector Tuning"));

        indexer("key").indexPending();

        verify(store).add(org.mockito.ArgumentMatchers.<List<Document>>argThat(added -> {
            Document vector = added.getFirst();
            return vector.getText().contains("Story: Pgvector Tuning")
                    && vector.getText().contains("Comment: HNSW recall improves")
                    && "Comment on: Pgvector Tuning".equals(vector.getMetadata().get("title"));
        }));
    }

    @Test
    void shortCircuitsProviderWideSpringAiAndTransportErrorsWithoutConsumingRetries() {
        var docs = List.of(doc(1), doc(2));
        when(documents.findIndexable(5, 100)).thenReturn(docs);

        for (RuntimeException error : List.of(
                new org.springframework.web.client.ResourceAccessException("timeout"),
                new org.springframework.ai.retry.TransientAiException("HTTP 503 - Service Unavailable"),
                new org.springframework.ai.retry.NonTransientAiException("HTTP 401 - {\n  \"error\": {\n    \"message\": \"Invalid API key\"\n  }\n}"),
                new org.springframework.ai.retry.NonTransientAiException("HTTP 403 - {\n  \"error\": {\n    \"message\": \"Forbidden\"\n  }\n}"),
                new org.springframework.ai.retry.NonTransientAiException("HTTP 429 - {\n  \"error\": {\n    \"message\": \"Rate limit reached\"\n  }\n}"),
                new org.springframework.ai.retry.NonTransientAiException("401 - Invalid API key"))) {
            org.mockito.Mockito.reset(store);
            doThrow(error).when(store).add(anyList());

            IndexingResult result = indexer("key").indexPending();

            assertThat(result.indexed()).isZero();
            assertThat(result.failed()).isEqualTo(2);
            verify(store, org.mockito.Mockito.times(1)).add(anyList());
        }
        verify(documents, never()).markFailed(any(), any());
    }

    @Test
    void nonTransientBadRequestFallsBackToIsolatePoisonDocument() {
        var good = doc(1);
        var poison = doc(2);
        when(documents.findIndexable(5, 100)).thenReturn(List.of(good, poison));
        lenient().doThrow(new org.springframework.ai.retry.NonTransientAiException("HTTP 400 - invalid input")).when(store).add(
                org.mockito.ArgumentMatchers.<List<Document>>argThat(
                        l -> l != null && l.stream().anyMatch(d -> d.getId().equals(poison.id().toString()))));

        IndexingResult result = indexer("key").indexPending();

        assertThat(result.indexed()).isEqualTo(1);
        assertThat(result.failed()).isEqualTo(1);
        verify(documents).markIndexed(List.of(good.id()), NOW);
        verify(documents).markFailed(poison.id(), "HTTP 400 - invalid input");
    }

    @Test
    void skipsOverlappingPassWhileLockIsHeld() throws Exception {
        var started = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        when(documents.findIndexable(5, 100)).thenAnswer(inv -> {
            started.countDown();
            release.await(5, java.util.concurrent.TimeUnit.SECONDS);
            return List.of();
        });
        var indexer = indexer("key");
        var thread = new Thread(indexer::indexPending);
        thread.start();
        assertThat(started.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

        IndexingResult concurrent = indexer.indexPending();
        release.countDown();
        thread.join(5000);

        assertThat(concurrent.indexed()).isZero();
        verify(documents, org.mockito.Mockito.times(1)).findIndexable(5, 100);
    }

    @Test
    void doesNothingWithoutApiKeyAndLeavesDocumentsPending() {
        IndexingResult result = indexer(" ").indexPending();

        assertThat(result.aiConfigured()).isFalse();
        verifyNoInteractions(store);
        verify(documents, never()).findIndexable(anyInt(), anyInt());
    }

    private static CommunityDocument doc(long hnId) {
        return new CommunityDocument(UUID.randomUUID(), hnId, DocumentType.STORY, null, "Title " + hnId, "Body",
                "alice", "https://news.ycombinator.com/item?id=" + hnId, null, 10,
                Instant.parse("2026-12-09T10:00:00Z"), "hash" + hnId);
    }
}
