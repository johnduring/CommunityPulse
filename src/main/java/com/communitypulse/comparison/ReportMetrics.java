package com.communitypulse.comparison;

/**
 * Measured A/B metrics for a single report.
 * Latency and token fields are nullable so demo mode never fabricates runtime measurements.
 */
public record ReportMetrics(
        int retrievedDocumentCount,
        int suppliedDocumentCount,
        int totalCitations,
        int validSourceReferences,
        int invalidOrUnsupportedReferences,
        int topicsWithoutCitations,
        int predictionsWithoutEvidence,
        Long llmLatencyMs,
        Long endToEndLatencyMs,
        Integer inputTokens,
        Integer outputTokens) {
}
