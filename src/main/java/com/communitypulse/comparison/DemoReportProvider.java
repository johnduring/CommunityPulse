package com.communitypulse.comparison;

import com.communitypulse.report.CommunityReport;
import com.communitypulse.report.DiscussionTopic;
import com.communitypulse.report.ReportMode;
import com.communitypulse.report.ReportProperties;
import com.communitypulse.report.SourceReference;
import com.communitypulse.report.WeeklyPrediction;
import com.communitypulse.retrieval.DateRange;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Provides clearly labeled static sample reports when no OpenAI API key is configured.
 * Never fabricates live latencies, token usage, or claims that a live RAG pipeline executed.
 */
@Component
public class DemoReportProvider {

    static final String DEMO_NOTICE =
            "DEMO MODE: Static sample reports are displayed because OPENAI_API_KEY is not configured "
                    + "(or demo mode was explicitly requested). No live OpenAI calls, embeddings, or pgvector "
                    + "retrieval were executed; latency and token measurements are intentionally omitted.";

    private final ReportProperties properties;

    public DemoReportProvider(ReportProperties properties) {
        this.properties = properties;
    }

    public ReportComparison sampleComparison(DateRange range, Instant generatedAt) {
        Duration span = Duration.between(range.from(), range.to());
        Instant sampleTime1 = range.to().minus(span.dividedBy(4));
        Instant sampleTime2 = range.to().minus(span.multipliedBy(2).dividedBy(3));

        var src1 = new SourceReference("SAMPLE-1", "Sample HN Thread: Local LLM Quantization Benchmarks",
                "https://news.ycombinator.com/item?id=90000001", sampleTime1);
        var src2 = new SourceReference("SAMPLE-2", "Sample HN Thread: PostgreSQL Vector Indexing Trade-offs",
                "https://news.ycombinator.com/item?id=90000002", sampleTime2);

        var baseline = new CommunityReport(
                ReportMode.BASELINE,
                properties.communityName(),
                range,
                "[SAMPLE BASELINE] Without retrieved discussions from this seven-day window, a traditional LLM "
                        + "can only speak in broad generalities about recurring Hacker News themes and cannot verify "
                        + "which specific threads appeared this week.",
                List.of(
                        new DiscussionTopic(
                                "General AI & Developer Tooling Themes (Unverified Sample)",
                                "Hacker News frequently discusses AI tooling and software engineering practices, "
                                        + "but specific threads from this window cannot be verified without retrieval.",
                                List.of())),
                List.of(
                        new WeeklyPrediction(
                                "Continued broad interest in AI developer workflows (Sample)",
                                "Based on general prior knowledge rather than retrieved discussions from this week.",
                                List.of())),
                "Sample baseline report. Live community discussions were not accessed; recent events cannot be verified.",
                "demo-sample (no live model called)",
                generatedAt,
                null,
                null,
                null,
                null,
                0,
                0,
                false,
                null);

        var rag = new CommunityReport(
                ReportMode.RAG,
                properties.communityName(),
                range,
                "[SAMPLE RAG] Illustrative grounded report showing how retrieved discussions supply concrete "
                        + "source references, timestamps, and evidence-backed rationale for upcoming-week predictions.",
                List.of(
                        new DiscussionTopic(
                                "Local LLM Quantization Benchmarks (Sample)",
                                "Sample retrieved discussion comparing memory footprint and accuracy across 4-bit models.",
                                List.of(src1)),
                        new DiscussionTopic(
                                "PostgreSQL Vector Indexing Trade-offs (Sample)",
                                "Sample retrieved discussion weighing HNSW index build times against recall in pgvector.",
                                List.of(src2))),
                List.of(
                        new WeeklyPrediction(
                                "Follow-up benchmarks comparing local inference engines (Sample Prediction)",
                                "Inference grounded in active sample discussion around quantization trade-offs; "
                                        + "this is a forward-looking estimate, not a verified historical fact.",
                                List.of(src1))),
                "Sample RAG report illustrating the structured output format. Configure OPENAI_API_KEY and run "
                        + "ingestion to generate live reports from real Hacker News discussions.",
                "demo-sample (no live model called)",
                generatedAt,
                null,
                null,
                null,
                null,
                0,
                0,
                false,
                null);

        var baselineMetrics = new ReportMetrics(0, 0, 0, 0, 0, 1, 1, null, null, null, null);
        var ragMetrics = new ReportMetrics(0, 0, 3, 0, 3, 0, 0, null, null, null, null);
        var summary = new ComparisonSummary(
                baselineMetrics,
                ragMetrics,
                List.of(),
                "DEMO MODE: Sample metrics only. Live retrieval did not run, so retrievedDocumentCount and "
                        + "suppliedDocumentCount are 0 and latency/token fields are null rather than fabricated.",
                List.of(
                        "Demo mode active: configure OPENAI_API_KEY to execute live baseline and RAG generation.",
                        "Sample RAG output demonstrates source-citation structure; live runs validate cited URLs "
                                + "against actual retrieved pgvector documents."));

        return new ReportComparison(
                UUID.randomUUID(),
                true,
                DEMO_NOTICE,
                properties.communityName(),
                range,
                generatedAt,
                baseline,
                rag,
                summary);
    }
}
