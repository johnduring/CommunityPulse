package com.communitypulse.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.communitypulse.config.AiProviderException;
import com.communitypulse.document.DocumentType;
import com.communitypulse.retrieval.DateRange;
import com.communitypulse.retrieval.RetrievedDocument;
import com.communitypulse.retrieval.SemanticRetriever;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

@ExtendWith(MockitoExtension.class)
class ReportGeneratorsTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final DateRange RANGE = new DateRange(NOW.minusSeconds(7 * 86_400), NOW);
    private static final String VALID_JSON = """
            {
              "executiveSummary": "Summary",
              "topics": [{"title": "T1", "summary": "S1", "sources": [{"id": "S1", "title": "Doc 1", "url": "https://news.ycombinator.com/item?id=1", "timestamp": "2026-12-09T10:00:00Z"}]}],
              "predictions": [{"statement": "P1", "rationale": "R1", "supportingSources": []}],
              "limitationsAndUncertainty": "Uncertain."
            }""";

    @Mock ChatModel chatModel;
    @Mock SemanticRetriever retriever;

    private BaselineReportGenerator baselineGenerator;
    private RagReportGenerator ragGenerator;

    @BeforeEach
    void setUp() {
        var props = new ReportProperties("Hacker News", 7, 6000, 800);
        var promptFactory = new ReportPromptFactory(props);
        var runner = new LlmReportRunner(chatModel, new ReportOutputParser(new ObjectMapper()), props, "gpt-4o-mini");
        baselineGenerator = new BaselineReportGenerator(promptFactory, runner);
        ragGenerator = new RagReportGenerator(retriever, promptFactory, runner);
    }

    @Test
    void baselineGeneratorNeverCallsRetrieverAndCapturesTokensAndLatency() {
        when(chatModel.call(any(Prompt.class))).thenReturn(response(VALID_JSON, "gpt-4o-mini", 120, 80));

        CommunityReport report = baselineGenerator.generate(RANGE, NOW);

        verifyNoInteractions(retriever);
        assertThat(report.mode()).isEqualTo(ReportMode.BASELINE);
        assertThat(report.retrievedDocumentCount()).isZero();
        assertThat(report.model()).isEqualTo("gpt-4o-mini");
        assertThat(report.inputTokens()).isEqualTo(120);
        assertThat(report.outputTokens()).isEqualTo(80);
        assertThat(report.llmLatencyMs()).isNotNull().isGreaterThanOrEqualTo(0L);
        assertThat(report.endToEndLatencyMs()).isNotNull().isGreaterThanOrEqualTo(report.llmLatencyMs());
    }

    @Test
    void ragGeneratorRetrievesContextAndIncludesItInPrompt() {
        var doc = new RetrievedDocument(UUID.randomUUID(), 1, DocumentType.STORY, "PGVector", "Details on HNSW",
                "https://news.ycombinator.com/item?id=1", Instant.parse("2026-12-09T10:00:00Z"), 0.9);
        when(retriever.retrieveDiverse(RANGE)).thenReturn(List.of(doc));
        when(chatModel.call(any(Prompt.class))).thenReturn(response(VALID_JSON, "gpt-4o-mini", 450, 150));

        var result = ragGenerator.generate(RANGE, NOW);

        var captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        assertThat(captor.getValue().getInstructions().get(1).getText())
                .contains("https://news.ycombinator.com/item?id=1")
                .contains("Details on HNSW");
        assertThat(result.report().mode()).isEqualTo(ReportMode.RAG);
        assertThat(result.report().retrievedDocumentCount()).isEqualTo(1);
        assertThat(result.report().suppliedDocumentCount()).isEqualTo(1);
        assertThat(result.retrievedDocuments()).containsExactly(doc);
        assertThat(result.suppliedDocuments()).containsExactly(doc);
    }

    @Test
    void ragGeneratorHandlesEmptyRetrievalResultsWithoutCrashing() {
        when(retriever.retrieveDiverse(RANGE)).thenReturn(List.of());
        when(chatModel.call(any(Prompt.class))).thenReturn(response(VALID_JSON, "gpt-4o-mini", 90, 40));

        var result = ragGenerator.generate(RANGE, NOW);

        assertThat(result.report().retrievedDocumentCount()).isZero();
        assertThat(result.retrievedDocuments()).isEmpty();
    }

    @Test
    void wrapsAiProviderFailuresAsAiProviderException() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("upstream 503"));

        assertThatThrownBy(() -> baselineGenerator.generate(RANGE, NOW))
                .isInstanceOf(AiProviderException.class)
                .hasMessageContaining("BASELINE");
    }

    @Test
    void handlesNullAndMalformedChatResponsesGracefully() {
        when(chatModel.call(any(Prompt.class))).thenReturn(null);

        CommunityReport report = baselineGenerator.generate(RANGE, NOW);

        assertThat(report.malformedOutput()).isTrue();
        assertThat(report.model()).isEqualTo("gpt-4o-mini");
        assertThat(report.inputTokens()).isNull();
        assertThat(report.outputTokens()).isNull();
    }

    @Test
    void ragGeneratorWrapsChatProviderFailures() {
        when(retriever.retrieveDiverse(RANGE)).thenReturn(List.of());
        when(chatModel.call(any(Prompt.class))).thenThrow(new RuntimeException("timeout"));

        assertThatThrownBy(() -> ragGenerator.generate(RANGE, NOW))
                .isInstanceOf(AiProviderException.class)
                .hasMessageContaining("RAG");
    }

    private static ChatResponse response(String text, String model, int promptTokens, int completionTokens) {
        var metadata = ChatResponseMetadata.builder()
                .model(model)
                .usage(new DefaultUsage(promptTokens, completionTokens))
                .build();
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))), metadata);
    }
}
