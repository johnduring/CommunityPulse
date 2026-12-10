package com.communitypulse.comparison;

import java.util.List;

/** Side-by-side measured metrics and objective observations without assuming either approach is superior. */
public record ComparisonSummary(
        ReportMetrics baseline,
        ReportMetrics rag,
        String evaluationCriteria,
        List<String> observations) {

    public ComparisonSummary {
        observations = observations == null ? List.of() : List.copyOf(observations);
    }
}
