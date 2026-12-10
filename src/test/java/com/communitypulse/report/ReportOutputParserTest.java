package com.communitypulse.report;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReportOutputParserTest {

    private final ReportOutputParser parser = new ReportOutputParser(new ObjectMapper());

    @Test
    void parsesValidStructuredJsonIncludingMarkdownFences() {
        String json = """
                ```json
                {
                  "executiveSummary": "Active week for databases.",
                  "topics": [
                    {
                      "title": "PostgreSQL Indexing",
                      "summary": "Debate on HNSW recall.",
                      "sources": [{"id": "S1", "title": "PG Thread", "url": "https://news.ycombinator.com/item?id=1", "timestamp": "2026-12-09T10:00:00Z"}]
                    }
                  ],
                  "predictions": [
                    {
                      "statement": "More vector benchmarks.",
                      "rationale": "Strong engagement this week.",
                      "supportingSources": [{"id": "S1", "title": "PG Thread", "url": "https://news.ycombinator.com/item?id=1", "timestamp": "invalid-ts"}]
                    }
                  ],
                  "limitationsAndUncertainty": "Sampled top discussions only."
                }
                ```""";

        var parsed = parser.parse(json);

        assertThat(parsed.malformed()).isFalse();
        assertThat(parsed.executiveSummary()).isEqualTo("Active week for databases.");
        assertThat(parsed.topics()).hasSize(1);
        assertThat(parsed.topics().getFirst().sources().getFirst().timestamp())
                .isEqualTo(Instant.parse("2026-12-09T10:00:00Z"));
        assertThat(parsed.predictions()).hasSize(1);
        assertThat(parsed.predictions().getFirst().supportingSources().getFirst().timestamp()).isNull();
    }

    @Test
    void handlesMalformedJsonGracefully() {
        var parsed = parser.parse("{not valid json");

        assertThat(parsed.malformed()).isTrue();
        assertThat(parsed.topics()).isEmpty();
        assertThat(parsed.predictions()).isEmpty();
        assertThat(parsed.limitationsAndUncertainty()).contains("malformed JSON");
        assertThat(parsed.rawExcerpt()).isEqualTo("{not valid json");
    }

    @Test
    void handlesBlankAndEmptyObjectResponsesAsMalformed() {
        assertThat(parser.parse("  ").malformed()).isTrue();
        assertThat(parser.parse("{}").malformed()).isTrue();
        assertThat(parser.parse("[1,2,3]").malformed()).isTrue();
    }
}
