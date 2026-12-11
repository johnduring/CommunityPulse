package com.communitypulse.comparison;

import com.communitypulse.report.CommunityReport;
import com.communitypulse.report.SourceReference;
import com.communitypulse.retrieval.RetrievedDocument;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * Computes deterministic A/B metrics for baseline and RAG reports.
 * Citation validation checks only whether a cited URL exists in the prompt-supplied source set for that report;
 * it does NOT verify factual accuracy or whether the cited source actually supports the surrounding claim.
 */
@Service
public class ComparisonService {

    static final String EVALUATION_CRITERIA =
            "Automated metrics compare retrieved vs. prompt-supplied document counts, citation grounding against "
                    + "only the source URLs supplied in the final LLM prompt, uncited topics/predictions, latency, "
                    + "and token usage. A valid source reference means the URL matches a source supplied to that "
                    + "report's prompt; it does not verify factual accuracy or claim entailment.";

    public ComparisonSummary compare(CommunityReport baseline, CommunityReport rag,
                                     List<RetrievedDocument> ragSuppliedToPrompt) {
        Set<String> suppliedUrls = ragSuppliedToPrompt.stream()
                .map(RetrievedDocument::sourceUrl)
                .map(ComparisonService::normalizeUrl)
                .filter(url -> !url.isBlank())
                .collect(Collectors.toCollection(java.util.LinkedHashSet::new));

        ReportMetrics baselineMetrics = measure(baseline, Set.of());
        ReportMetrics ragMetrics = measure(rag, suppliedUrls);
        return new ComparisonSummary(
                baselineMetrics, ragMetrics, List.copyOf(suppliedUrls), EVALUATION_CRITERIA,
                buildObservations(baseline, rag, baselineMetrics, ragMetrics));
    }

    private ReportMetrics measure(CommunityReport report, Set<String> allowedUrls) {
        List<SourceReference> allCitations = Stream.concat(
                        report.topics().stream().flatMap(t -> t.sources().stream()),
                        report.predictions().stream().flatMap(p -> p.supportingSources().stream()))
                .toList();

        int valid = (int) allCitations.stream().filter(ref -> isSupported(ref, allowedUrls)).count();
        int invalid = allCitations.size() - valid;
        int topicsWithoutCitations = (int) report.topics().stream().filter(t -> t.sources().isEmpty()).count();
        int predictionsWithoutEvidence = (int) report.predictions().stream()
                .filter(p -> p.supportingSources().stream().noneMatch(ref -> isSupported(ref, allowedUrls)))
                .count();

        return new ReportMetrics(
                report.retrievedDocumentCount(),
                report.suppliedDocumentCount(),
                allCitations.size(),
                valid,
                invalid,
                topicsWithoutCitations,
                predictionsWithoutEvidence,
                report.llmLatencyMs(),
                report.endToEndLatencyMs(),
                report.inputTokens(),
                report.outputTokens());
    }

    private List<String> buildObservations(CommunityReport baseline, CommunityReport rag,
                                           ReportMetrics b, ReportMetrics r) {
        List<String> notes = new ArrayList<>();
        if (r.retrievedDocumentCount() == 0) {
            notes.add("RAG retrieved 0 community documents for this window, so it had no retrieved grounding advantage over baseline.");
        } else if (r.suppliedDocumentCount() < r.retrievedDocumentCount()) {
            notes.add("RAG retrieved %d document(s) and supplied %d to the prompt within the context token budget; baseline retrieved 0."
                    .formatted(r.retrievedDocumentCount(), r.suppliedDocumentCount()));
        } else {
            notes.add("RAG retrieved and supplied %d community document(s) to the prompt; baseline retrieved 0."
                    .formatted(r.suppliedDocumentCount()));
        }
        notes.add("Verified retrieved-source citations: RAG=%d/%d, Baseline=%d/%d (unsupported/invalid: RAG=%d, Baseline=%d)."
                .formatted(r.validSourceReferences(), r.totalCitations(),
                        b.validSourceReferences(), b.totalCitations(),
                        r.invalidOrUnsupportedReferences(), b.invalidOrUnsupportedReferences()));
        if (r.topicsWithoutCitations() > 0 || b.topicsWithoutCitations() > 0) {
            notes.add("Topics without citations: RAG=%d, Baseline=%d."
                    .formatted(r.topicsWithoutCitations(), b.topicsWithoutCitations()));
        }
        if (r.predictionsWithoutEvidence() > 0 || b.predictionsWithoutEvidence() > 0) {
            notes.add("Predictions without supporting sources: RAG=%d, Baseline=%d."
                    .formatted(r.predictionsWithoutEvidence(), b.predictionsWithoutEvidence()));
        }
        if (b.endToEndLatencyMs() != null && r.endToEndLatencyMs() != null) {
            notes.add("End-to-end latency: RAG=%dms (LLM=%dms), Baseline=%dms (LLM=%dms)."
                    .formatted(r.endToEndLatencyMs(), r.llmLatencyMs(), b.endToEndLatencyMs(), b.llmLatencyMs()));
        }
        if (b.inputTokens() != null && r.inputTokens() != null) {
            notes.add("Token usage (input/output): RAG=%d/%s, Baseline=%d/%s."
                    .formatted(r.inputTokens(), formatNullable(r.outputTokens()),
                            b.inputTokens(), formatNullable(b.outputTokens())));
        }
        if (baseline.malformedOutput() || rag.malformedOutput()) {
            notes.add("Malformed structured output detected: Baseline=%s, RAG=%s."
                    .formatted(baseline.malformedOutput(), rag.malformedOutput()));
        }
        return notes;
    }

    private static boolean isSupported(SourceReference ref, Set<String> allowedUrls) {
        if (ref == null || ref.url() == null) {
            return false;
        }
        String normalized = normalizeUrl(ref.url());
        return !normalized.isBlank() && allowedUrls.contains(normalized);
    }

    private static String normalizeUrl(String url) {
        return url == null ? "" : url.strip();
    }

    private static String formatNullable(Integer value) {
        return value == null ? "n/a" : value.toString();
    }
}
