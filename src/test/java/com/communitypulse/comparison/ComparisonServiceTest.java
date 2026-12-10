package com.communitypulse.comparison;

import static org.assertj.core.api.Assertions.assertThat;

import com.communitypulse.document.DocumentType;
import com.communitypulse.report.CommunityReport;
import com.communitypulse.report.DiscussionTopic;
import com.communitypulse.report.ReportMode;
import com.communitypulse.report.SourceReference;
import com.communitypulse.report.WeeklyPrediction;
import com.communitypulse.retrieval.DateRange;
import com.communitypulse.retrieval.RetrievedDocument;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ComparisonServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final DateRange RANGE = new DateRange(NOW.minusSeconds(7 * 86_400), NOW);

    private final ComparisonService service = new ComparisonService();

    @Test
    void computesCitationValidityAndMetricsAccurately() {
        var retrieved = List.of(retrieved(1), retrieved(2));
        var validRef = new SourceReference("S1", "Doc 1", "https://news.ycombinator.com/item?id=1", NOW);
        var hallucinatedRef = new SourceReference("S9", "Fake", "https://news.ycombinator.com/item?id=999", NOW);

        var baseline = report(ReportMode.BASELINE,
                List.of(new DiscussionTopic("T1", "S1", List.of(hallucinatedRef)),
                        new DiscussionTopic("T2", "S2", List.of())),
                List.of(new WeeklyPrediction("P1", "R1", List.of())),
                0, 200L, 210L, 100, 50, false);

        var rag = report(ReportMode.RAG,
                List.of(new DiscussionTopic("T1", "S1", List.of(validRef, hallucinatedRef))),
                List.of(new WeeklyPrediction("P1", "R1", List.of(validRef))),
                2, 350L, 480L, 500, 120, false);

        ComparisonSummary summary = service.compare(baseline, rag, retrieved);

        assertThat(summary.baseline().totalCitations()).isEqualTo(1);
        assertThat(summary.baseline().validSourceReferences()).isZero();
        assertThat(summary.baseline().invalidOrUnsupportedReferences()).isEqualTo(1);
        assertThat(summary.baseline().topicsWithoutCitations()).isEqualTo(1);
        assertThat(summary.baseline().predictionsWithoutEvidence()).isEqualTo(1);

        assertThat(summary.rag().retrievedDocumentCount()).isEqualTo(2);
        assertThat(summary.rag().totalCitations()).isEqualTo(3);
        assertThat(summary.rag().validSourceReferences()).isEqualTo(2);
        assertThat(summary.rag().invalidOrUnsupportedReferences()).isEqualTo(1);
        assertThat(summary.rag().topicsWithoutCitations()).isZero();
        assertThat(summary.rag().predictionsWithoutEvidence()).isZero();
        assertThat(summary.evaluationCriteria()).contains("does not verify factual accuracy");
        assertThat(summary.observations()).anySatisfy(o -> assertThat(o).contains("480ms"));
    }

    @Test
    void doesNotClaimRagAdvantageWhenRetrievalReturnedZeroDocuments() {
        var baseline = report(ReportMode.BASELINE, List.of(), List.of(), 0, 100L, 100L, 50, 20, false);
        var rag = report(ReportMode.RAG, List.of(), List.of(), 0, 110L, 130L, 60, 20, true);

        ComparisonSummary summary = service.compare(baseline, rag, List.of());

        assertThat(summary.observations())
                .anySatisfy(o -> assertThat(o).contains("RAG retrieved 0 community documents"))
                .anySatisfy(o -> assertThat(o).contains("Malformed structured output detected"));
    }

    private static RetrievedDocument retrieved(long id) {
        return new RetrievedDocument(UUID.randomUUID(), id, DocumentType.STORY, "Doc " + id, "Body",
                "https://news.ycombinator.com/item?id=" + id, NOW, 0.9);
    }

    private static CommunityReport report(ReportMode mode, List<DiscussionTopic> topics,
                                          List<WeeklyPrediction> predictions, int retrievedCount,
                                          Long llmMs, Long e2eMs, Integer inTokens, Integer outTokens,
                                          boolean malformed) {
        return new CommunityReport(mode, "Hacker News", RANGE, "Summary", topics, predictions, "Limits",
                "gpt-4o-mini", NOW, llmMs, e2eMs, inTokens, outTokens, retrievedCount, malformed, null);
    }
}
