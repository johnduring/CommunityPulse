package com.communitypulse.report;

import com.communitypulse.retrieval.DateRange;
import java.time.Instant;
import java.util.List;

/**
 * Structured Community Voices report returned by both baseline and RAG generators.
 * Latency and token fields are nullable so demo mode never fabricates runtime measurements.
 */
public record CommunityReport(
        ReportMode mode,
        String communityName,
        DateRange reportingPeriod,
        String executiveSummary,
        List<DiscussionTopic> topics,
        List<WeeklyPrediction> predictions,
        String limitationsAndUncertainty,
        String model,
        Instant generatedAt,
        Long llmLatencyMs,
        Long endToEndLatencyMs,
        Integer inputTokens,
        Integer outputTokens,
        int retrievedDocumentCount,
        int suppliedDocumentCount,
        boolean malformedOutput,
        String rawOutputExcerpt) {

    public CommunityReport {
        topics = topics == null ? List.of() : List.copyOf(topics);
        predictions = predictions == null ? List.of() : List.copyOf(predictions);
    }
}
