package com.communitypulse.ingestion;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(IngestionController.class)
class IngestionControllerTest {

    private static final IngestionRun RUNNING = IngestionRun.started(5L, Instant.parse("2026-12-10T12:00:00Z"));

    @Autowired MockMvc mvc;
    @MockitoBean IngestionService service;

    @Test
    void manualTriggerReturnsAcceptedWithRun() throws Exception {
        when(service.startAsync()).thenReturn(RUNNING);

        mvc.perform(post("/api/ingestion/run"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").value(5))
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test
    void manualTriggerWhileRunningReturnsConflict() throws Exception {
        when(service.startAsync()).thenThrow(new IngestionInProgressException());

        mvc.perform(post("/api/ingestion/run"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("An ingestion run is already in progress"));
    }

    @Test
    void latestRunReturnsNotFoundWhenNeverRun() throws Exception {
        when(service.latestRun()).thenReturn(Optional.empty());

        mvc.perform(get("/api/ingestion/runs/latest")).andExpect(status().isNotFound());
    }

    @Test
    void latestRunReturnsStatus() throws Exception {
        when(service.latestRun()).thenReturn(Optional.of(RUNNING));

        mvc.perform(get("/api/ingestion/runs/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startedAt").value("2026-12-10T12:00:00Z"));
    }
}
