package com.communitypulse.report;

import com.communitypulse.retrieval.DateRange;
import java.time.Instant;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.stereotype.Service;

/**
 * Generates the traditional (non-RAG) Community Voices report.
 * Intentionally has no dependency on retrieval or vector storage.
 */
@Service
public class BaselineReportGenerator {

    private final ReportPromptFactory promptFactory;
    private final LlmReportRunner runner;

    public BaselineReportGenerator(ReportPromptFactory promptFactory, LlmReportRunner runner) {
        this.promptFactory = promptFactory;
        this.runner = runner;
    }

    public CommunityReport generate(DateRange reportingPeriod, Instant generatedAt) {
        long startNanos = System.nanoTime();
        Prompt prompt = promptFactory.baselinePrompt(reportingPeriod);
        return runner.run(ReportMode.BASELINE, prompt, reportingPeriod, generatedAt, 0, 0, startNanos);
    }
}
