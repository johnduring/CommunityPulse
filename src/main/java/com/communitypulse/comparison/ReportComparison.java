package com.communitypulse.comparison;

import com.communitypulse.report.CommunityReport;
import com.communitypulse.retrieval.DateRange;
import java.time.Instant;
import java.util.UUID;

/** Persisted and API-exposed paired A/B comparison result. */
public record ReportComparison(
        UUID id,
        boolean demoMode,
        String demoNotice,
        String communityName,
        DateRange reportingPeriod,
        Instant generatedAt,
        CommunityReport baseline,
        CommunityReport rag,
        ComparisonSummary comparison) {
}
