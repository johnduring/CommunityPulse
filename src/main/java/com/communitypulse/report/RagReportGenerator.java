package com.communitypulse.report;

import com.communitypulse.retrieval.DateRange;
import com.communitypulse.retrieval.RetrievedDocument;
import com.communitypulse.retrieval.SemanticRetriever;
import java.time.Instant;
import java.util.List;
import org.springframework.ai.chat.prompt.Prompt;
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
        Prompt prompt = promptFactory.ragPrompt(reportingPeriod, retrieved);
        CommunityReport report = runner.run(
                ReportMode.RAG, prompt, reportingPeriod, generatedAt, retrieved.size(), startNanos);
        return new RagGenerationResult(report, retrieved);
    }

    public record RagGenerationResult(CommunityReport report, List<RetrievedDocument> retrievedDocuments) {
    }
}
