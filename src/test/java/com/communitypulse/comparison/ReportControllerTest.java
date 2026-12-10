package com.communitypulse.comparison;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.communitypulse.config.AiNotConfiguredException;
import com.communitypulse.config.AiProviderException;
import com.communitypulse.report.ReportProperties;
import com.communitypulse.retrieval.DateRange;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReportController.class)
class ReportControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final ReportComparison SAMPLE = new DemoReportProvider(new ReportProperties("Hacker News", 7, 6000, 800))
            .sampleComparison(new DateRange(NOW.minusSeconds(7 * 86_400), NOW), NOW);

    @Autowired MockMvc mvc;
    @MockitoBean ReportOrchestrationService orchestration;

    @Test
    void postReportsGeneratesComparison() throws Exception {
        when(orchestration.generate(null, false)).thenReturn(SAMPLE);

        mvc.perform(post("/api/reports"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.communityName").value("Hacker News"));
    }

    @Test
    void postReportsReturnsServiceUnavailableWithoutApiKey() throws Exception {
        when(orchestration.generate(null, false)).thenThrow(new AiNotConfiguredException());

        mvc.perform(post("/api/reports"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("OPENAI_API_KEY")));
    }

    @Test
    void postReportsReturnsBadGatewayWhenProviderFails() throws Exception {
        when(orchestration.generate(7, false)).thenThrow(new AiProviderException("upstream error", null));

        mvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"windowDays\":7}"))
                .andExpect(status().isBadGateway());
    }

    @Test
    void postReportsRejectsInvalidWindowDays() throws Exception {
        when(orchestration.generate(99, false)).thenThrow(new IllegalArgumentException("windowDays must be between 1 and 30"));

        mvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"windowDays\":99}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void latestReturnsNotFoundWhenNonePersisted() throws Exception {
        when(orchestration.latest()).thenReturn(Optional.empty());

        mvc.perform(get("/api/reports/latest")).andExpect(status().isNotFound());
    }

    @Test
    void latestReturnsPersistedComparison() throws Exception {
        when(orchestration.latest()).thenReturn(Optional.of(SAMPLE));

        mvc.perform(get("/api/reports/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(SAMPLE.id().toString()));
    }

    @Test
    void postReportsReturnsConflictWhenAlreadyGenerating() throws Exception {
        when(orchestration.generate(null, false)).thenThrow(new ReportInProgressException());

        mvc.perform(post("/api/reports"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A live report generation is already in progress"));
    }

    @Test
    void demoEndpointRejectsInvalidWindowDays() throws Exception {
        when(orchestration.generate(99, true)).thenThrow(new IllegalArgumentException("windowDays must be between 1 and 30"));

        mvc.perform(get("/api/reports/demo").param("windowDays", "99")).andExpect(status().isBadRequest());
    }

    @Test
    void demoEndpointReturnsLabeledSample() throws Exception {
        when(orchestration.generate(null, true)).thenReturn(SAMPLE);

        mvc.perform(get("/api/reports/demo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demoMode").value(true))
                .andExpect(jsonPath("$.baseline.llmLatencyMs").doesNotExist());
    }
}
