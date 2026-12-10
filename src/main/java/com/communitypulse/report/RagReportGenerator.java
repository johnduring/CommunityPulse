package com.communitypulse.report;

import com.communitypulse.report.ReportPromptFactory.RagPrompt;
import com.communitypulse.retrieval.DateRange;
import com.communitypulse.retrieval.RetrievedDocument;
import com.communitypulse.retrieval.SemanticRetriever;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/** Generates the RAG-powered Community Voices report grounded in date-filtered semantic retrieval. */
@Service
public class RagReportGenerator {

    private final SemanticRetriever retriever;
    private final ReportPromptFactory promptFactory;
    private final LlmReportRunner runner;

    public RagReportGenerator(SemanticRetriever retriever, ReportPromptFactory promptFactory, LlmReportRunner runner) {
        this.retriever = retriever;
        this.promptFactory = promptFactory;
        this.runner = runner;
    }

    public RagGenerationResult generate(DateRange reportingPeriod, Instant generatedAt) {
        long startNanos = System.nanoTime();
        List<RetrievedDocument> retrieved = retriever.retrieveDiverse(reportingPeriod);
        RagPrompt ragPrompt = promptFactory.buildRagPrompt(reportingPeriod, retrieved);
        List<RetrievedDocument> supplied = ragPrompt.suppliedDocuments();
        CommunityReport report = runner.run(
                ReportMode.RAG, ragPrompt.prompt(), reportingPeriod, generatedAt,
                retrieved.size(), supplied.size(), startNanos);
        return new RagGenerationResult(report, retrieved, supplied);
    }

    public record RagGenerationResult(
            CommunityReport report,
            List<RetrievedDocument> retrievedDocuments,
            List<RetrievedDocument> suppliedDocuments) {
    }
}
