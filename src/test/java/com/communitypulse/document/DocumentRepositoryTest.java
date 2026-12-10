package com.communitypulse.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/** Runs the real Liquibase schema against pgvector-enabled PostgreSQL. Skipped when Docker is unavailable. */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@Import(DocumentRepository.class)
@TestPropertySource(properties = "DB_PASSWORD=unused-overridden-by-testcontainers")
class DocumentRepositoryTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    @Autowired DocumentRepository repository;

    @Test
    void storesNewDocumentAsPendingAndRoundTripsFields() {
        CommunityDocument doc = document(100, "hash-a");

        assertThat(repository.insertIfNew(doc, Instant.now())).isTrue();

        assertThat(repository.findByHnId(100)).contains(doc);
        assertThat(repository.countByIndexStatus(IndexStatus.PENDING)).isEqualTo(1);
    }

    @Test
    void rejectsDuplicateHnId() {
        repository.insertIfNew(document(100, "hash-a"), Instant.now());

        assertThat(repository.insertIfNew(document(100, "hash-b"), Instant.now())).isFalse();
    }

    @Test
    void rejectsDuplicateContentHash() {
        repository.insertIfNew(document(100, "hash-a"), Instant.now());

        assertThat(repository.insertIfNew(document(101, "hash-a"), Instant.now())).isFalse();
    }

    private static CommunityDocument document(long hnId, String hash) {
        return new CommunityDocument(UUID.randomUUID(), hnId, DocumentType.STORY, null, "Title", "Body",
                "alice", "https://news.ycombinator.com/item?id=" + hnId, "https://example.com", 10,
                Instant.parse("2026-12-09T10:15:30Z"), hash);
    }
}
