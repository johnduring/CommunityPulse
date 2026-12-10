package com.communitypulse.comparison;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Persists paired A/B comparison payloads as JSONB so the latest report survives restarts. */
@Repository
public class ReportComparisonRepository {

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    public ReportComparisonRepository(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void save(ReportComparison comparison) {
        jdbc.sql("""
                        INSERT INTO report_comparison (id, generated_at, demo_mode, payload)
                        VALUES (:id, :generatedAt, :demoMode, CAST(:payload AS jsonb))
                        """)
                .param("id", comparison.id())
                .param("generatedAt", comparison.generatedAt().atOffset(ZoneOffset.UTC))
                .param("demoMode", comparison.demoMode())
                .param("payload", serialize(comparison))
                .update();
    }

    public Optional<ReportComparison> findLatest() {
        return jdbc.sql("SELECT payload::text FROM report_comparison ORDER BY generated_at DESC LIMIT 1")
                .query(String.class)
                .optional()
                .map(this::deserialize);
    }

    private String serialize(ReportComparison comparison) {
        try {
            return objectMapper.writeValueAsString(comparison);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize report comparison", e);
        }
    }

    private ReportComparison deserialize(String json) {
        try {
            return objectMapper.readValue(json, ReportComparison.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize persisted report comparison", e);
        }
    }
}
