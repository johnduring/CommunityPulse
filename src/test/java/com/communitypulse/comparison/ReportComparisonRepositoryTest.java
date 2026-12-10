package com.communitypulse.comparison;

import static org.assertj.core.api.Assertions.assertThat;

import com.communitypulse.report.ReportProperties;
import com.communitypulse.retrieval.DateRange;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/** Verifies Liquibase migration 003 and JSONB round-trip against PostgreSQL. Skipped without Docker. */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@Import({ReportComparisonRepository.class, ReportComparisonRepositoryTest.JsonConfig.class})
@TestPropertySource(properties = "DB_PASSWORD=unused-overridden-by-testcontainers")
class ReportComparisonRepositoryTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>(DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres"));

    @TestConfiguration
    static class JsonConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().registerModule(new JavaTimeModule());
        }
    }

    @Autowired ReportComparisonRepository repository;

    @Test
    void persistsAndReturnsLatestComparison() {
        var provider = new DemoReportProvider(new ReportProperties("Hacker News", 7, 6000, 800));
        Instant older = Instant.parse("2026-12-09T12:00:00Z");
        Instant newer = Instant.parse("2026-12-10T12:00:00Z");
        var first = provider.sampleComparison(new DateRange(older.minusSeconds(86_400), older), older);
        var second = provider.sampleComparison(new DateRange(newer.minusSeconds(86_400), newer), newer);

        repository.save(first);
        repository.save(second);

        assertThat(repository.findLatest()).contains(second);
    }
}
