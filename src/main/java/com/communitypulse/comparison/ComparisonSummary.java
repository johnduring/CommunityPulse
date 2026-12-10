package com.communitypulse.comparison;

import java.util.List;

/**
 * Side-by-side measured metrics and objective observations without assuming either approach is superior.
 * {@code verifiedSourceUrls} lists the exact source URLs supplied to the RAG prompt so the UI can badge citations.
 */
public record ComparisonSummary(
        ReportMetrics baseline,
        ReportMetrics rag,
        List<String> verifiedSourceUrls,
        String evaluationCriteria,
        List<String> observations) {

    public ComparisonSummary {
        verifiedSourceUrls = verifiedSourceUrls == null ? List.of() : List.copyOf(verifiedSourceUrls);
        observations = observations == null ? List.of() : List.copyOf(observations);
    }
}
