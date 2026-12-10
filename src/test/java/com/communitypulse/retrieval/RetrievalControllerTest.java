package com.communitypulse.retrieval;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.communitypulse.config.AiNotConfiguredException;
import com.communitypulse.document.DocumentRepository;
import com.communitypulse.document.DocumentType;
import com.communitypulse.document.FrequentlyRetrieved;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({RetrievalController.class, IndexingController.class})
@Import(RetrievalControllerTest.FixedClock.class)
class RetrievalControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

    @TestConfiguration
    static class FixedClock {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }
    }

    @Autowired MockMvc mvc;
    @MockitoBean SemanticRetriever retriever;
    @MockitoBean DocumentRepository documents;
    @MockitoBean EmbeddingIndexer indexer;

    @Test
    void searchDefaultsToTheLastSevenDays() throws Exception {
        var result = new RetrievedDocument(UUID.randomUUID(), 1, DocumentType.STORY, "T", "text",
                "https://news.ycombinator.com/item?id=1", NOW.minusSeconds(60), 0.9);
        when(retriever.search(eq("rust"), eq(new DateRange(NOW.minusSeconds(7 * 86_400), NOW)), eq(10)))
                .thenReturn(List.of(result));

        mvc.perform(get("/api/documents/search").param("q", "rust"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].sourceUrl").value("https://news.ycombinator.com/item?id=1"));
    }

    @Test
    void blankQueryIsRejected() throws Exception {
        mvc.perform(get("/api/documents/search").param("q", " ")).andExpect(status().isBadRequest());
        verifyNoInteractions(retriever);
    }

    @Test
    void overlyLongQueryIsRejected() throws Exception {
        mvc.perform(get("/api/documents/search").param("q", "a".repeat(501)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(retriever);
    }

    @Test
    void nonPositiveLimitIsClampedToOne() throws Exception {
        when(retriever.search(any(), any(), anyInt())).thenReturn(List.of());

        mvc.perform(get("/api/documents/search").param("q", "x").param("limit", "0"))
                .andExpect(status().isOk());

        verify(retriever).search(eq("x"), any(), eq(1));
    }

    @Test
    void invertedRangeIsRejected() throws Exception {
        mvc.perform(get("/api/documents/search").param("q", "x")
                        .param("from", "2026-12-10T00:00:00Z").param("to", "2026-12-01T00:00:00Z"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void limitIsClamped() throws Exception {
        when(retriever.search(any(), any(), anyInt())).thenReturn(List.of());

        mvc.perform(get("/api/documents/search").param("q", "x").param("limit", "9999")).andExpect(status().isOk());

        verify(retriever).search(eq("x"), any(), eq(50));
    }

    @Test
    void missingApiKeyIsReportedAsServiceUnavailable() throws Exception {
        when(retriever.search(any(), any(), anyInt())).thenThrow(new AiNotConfiguredException());

        mvc.perform(get("/api/documents/search").param("q", "x")).andExpect(status().isServiceUnavailable());
    }

    @Test
    void exposesMostRetrievedDiscussions() throws Exception {
        when(documents.findMostRetrieved(10)).thenReturn(List.of(new FrequentlyRetrieved(
                1, DocumentType.STORY, "Title", "https://news.ycombinator.com/item?id=1", 4, NOW)));

        mvc.perform(get("/api/documents/top-retrieved"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].retrievalCount").value(4));
    }

    @Test
    void indexingStatusIsExposed() throws Exception {
        when(indexer.status()).thenReturn(IndexingResult.of(0, 0, false, 30, 10, 2));

        mvc.perform(get("/api/indexing/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unindexed").value(12))
                .andExpect(jsonPath("$.totalDocuments").value(42))
                .andExpect(jsonPath("$.indexedDocuments").value(30))
                .andExpect(jsonPath("$.pendingDocuments").value(10))
                .andExpect(jsonPath("$.failedDocuments").value(2))
                .andExpect(jsonPath("$.coveragePercent").value(71.4))
                .andExpect(jsonPath("$.aiConfigured").value(false));
    }
}
