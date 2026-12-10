package com.communitypulse.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import com.communitypulse.document.CommunityDocument;
import com.communitypulse.document.DocumentRepository;
import com.communitypulse.document.DocumentType;
import com.communitypulse.document.IndexStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * End-to-end indexing and retrieval against real pgvector, with a deterministic keyword-based embedding model
 * (no OpenAI calls). Skipped automatically when Docker is unavailable.
 */
@SpringBootTest(properties = {
        "OPENAI_API_KEY=test-key-never-sent", "DB_PASSWORD=unused-overridden-by-testcontainers",
        "communitypulse.ingestion.schedule-enabled=false"})
@Testcontainers(disabledWithoutDocker = true)
@Import(VectorRetrievalIntegrationTest.StubEmbeddingConfig.class)
class VectorRetrievalIntegrationTest {

    private static final List<String> KEYWORDS = List.of("kubernetes", "rust", "privacy");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    @TestConfiguration
    static class StubEmbeddingConfig {
        @Bean
        @Primary
        StubEmbeddingModel stubEmbeddingModel() {
            return new StubEmbeddingModel();
        }
    }

    static class StubEmbeddingModel implements EmbeddingModel {
        final AtomicBoolean failing = new AtomicBoolean();

        @Override
        public EmbeddingResponse call(EmbeddingRequest request) {
            if (failing.get()) {
                throw new IllegalStateException("provider unavailable");
            }
            List<String> inputs = request.getInstructions();
            List<Embedding> embeddings = java.util.stream.IntStream.range(0, inputs.size())
                    .mapToObj(i -> new Embedding(vector(inputs.get(i)), i)).toList();
            return new EmbeddingResponse(embeddings);
        }

        @Override
        public float[] embed(Document document) {
            return vector(document.getText());
        }

        private static float[] vector(String text) {
            float[] v = new float[1536];
            v[KEYWORDS.size()] = 0.01f; // never a zero vector
            for (int i = 0; i < KEYWORDS.size(); i++) {
                v[i] = text.toLowerCase().contains(KEYWORDS.get(i)) ? 1f : 0f;
            }
            return v;
        }
    }

    @Autowired DocumentRepository documents;
    @Autowired EmbeddingIndexer indexer;
    @Autowired SemanticRetriever retriever;
    @Autowired StubEmbeddingModel embeddings;
    @Autowired Clock clock;

    @Test
    void failedDocumentsAreRetriedAndRetrievalHonoursTheDateRange() {
        Instant now = clock.instant();
        var recentKube = document(9001, "Kubernetes 2.0 released", now.minus(Duration.ofDays(1)));
        var recentRust = document(9002, "Rust in the kernel", now.minus(Duration.ofDays(2)));
        var oldKube = document(9003, "Kubernetes retrospective", now.minus(Duration.ofDays(10)));
        List.of(recentKube, recentRust, oldKube).forEach(doc -> documents.insertIfNew(doc, now));

        embeddings.failing.set(true);
        IndexingResult failed = indexer.indexPending();
        assertThat(failed.indexed()).isZero();
        assertThat(documents.countByIndexStatus(IndexStatus.FAILED)).isEqualTo(3);

        embeddings.failing.set(false);
        IndexingResult retried = indexer.indexPending();
        assertThat(retried.indexed()).isEqualTo(3);
        assertThat(documents.countByIndexStatus(IndexStatus.INDEXED)).isEqualTo(3);

        DateRange lastWeek = new DateRange(now.minus(Duration.ofDays(7)), now);
        List<RetrievedDocument> results = retriever.search("kubernetes", lastWeek, 10);

        assertThat(results).extracting(RetrievedDocument::hnId).contains(9001L).doesNotContain(9003L);
        assertThat(results.getFirst().hnId()).isEqualTo(9001L);
        assertThat(results.getFirst().sourceUrl()).endsWith("9001");

        retriever.retrieveDiverse(lastWeek);
        assertThat(documents.findMostRetrieved(5)).isNotEmpty();
    }

    private static CommunityDocument document(long hnId, String title, Instant createdAt) {
        return new CommunityDocument(UUID.randomUUID(), hnId, DocumentType.STORY, null, title, "",
                "alice", "https://news.ycombinator.com/item?id=" + hnId, null, 100, createdAt, "hash-" + hnId);
    }
}
