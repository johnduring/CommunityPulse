package com.communitypulse.report;

import com.communitypulse.config.AiProviderException;
import com.communitypulse.report.ReportOutputParser.ParsedReport;
import com.communitypulse.retrieval.DateRange;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Executes a chat prompt against the shared ChatModel and captures latency, tokens, and parsed structure. */
@Component
class LlmReportRunner {

    private static final Logger log = LoggerFactory.getLogger(LlmReportRunner.class);

    private final ChatModel chatModel;
    private final ReportOutputParser parser;
    private final ReportProperties properties;
    private final String configuredModel;

    LlmReportRunner(ChatModel chatModel, ReportOutputParser parser, ReportProperties properties,
                    @Value("${spring.ai.openai.chat.options.model:gpt-4o-mini}") String configuredModel) {
        this.chatModel = chatModel;
        this.parser = parser;
        this.properties = properties;
        this.configuredModel = configuredModel;
    }

    CommunityReport run(ReportMode mode, Prompt prompt, DateRange reportingPeriod, Instant generatedAt,
                        int retrievedCount, int suppliedCount, long endToEndStartNanos) {
        long llmStartNanos = System.nanoTime();
        ChatResponse response = callModel(mode, prompt);
        long llmLatencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - llmStartNanos);
        long endToEndLatencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - endToEndStartNanos);

        String content = extractContent(response);
        ParsedReport parsed = parser.parse(content);
        ChatResponseMetadata metadata = response == null ? null : response.getMetadata();
        Usage usage = metadata == null ? null : metadata.getUsage();
        String model = metadata != null && metadata.getModel() != null && !metadata.getModel().isBlank()
                ? metadata.getModel()
                : configuredModel;

        return new CommunityReport(
                mode,
                properties.communityName(),
                reportingPeriod,
                parsed.executiveSummary(),
                parsed.topics(),
                parsed.predictions(),
                parsed.limitationsAndUncertainty(),
                model,
                generatedAt,
                llmLatencyMs,
                endToEndLatencyMs,
                usage == null ? null : usage.getPromptTokens(),
                usage == null ? null : usage.getCompletionTokens(),
                retrievedCount,
                suppliedCount,
                parsed.malformed(),
                parsed.rawExcerpt());
    }

    private ChatResponse callModel(ReportMode mode, Prompt prompt) {
        try {
            return chatModel.call(prompt);
        } catch (RuntimeException e) {
            log.error("{} report generation failed: {}", mode, e.getMessage());
            throw new AiProviderException("AI provider failed during " + mode + " report generation", e);
        }
    }

    private static String extractContent(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return "";
        }
        return response.getResult().getOutput().getText();
    }
}
