package com.communitypulse.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Parses and validates structured JSON output from the LLM, falling back gracefully on malformed responses
 * instead of aborting the A/B comparison.
 */
@Component
public class ReportOutputParser {

    private static final Logger log = LoggerFactory.getLogger(ReportOutputParser.class);
    private static final int MAX_EXCERPT_LENGTH = 500;

    private final ObjectMapper objectMapper;

    public ReportOutputParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedReport parse(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return malformed("Model returned an empty response.", rawText);
        }
        String candidate = stripCodeFences(rawText.strip());
        try {
            JsonNode root = objectMapper.readTree(candidate);
            if (!root.isObject()) {
                return malformed("Model output was not a JSON object.", rawText);
            }
            String summary = textOrEmpty(root, "executiveSummary");
            List<DiscussionTopic> topics = parseTopics(root.path("topics"));
            List<WeeklyPrediction> predictions = parsePredictions(root.path("predictions"));
            String limitations = textOrEmpty(root, "limitationsAndUncertainty");
            if (summary.isBlank() && topics.isEmpty() && predictions.isEmpty()) {
                return malformed("Model JSON omitted executiveSummary, topics, and predictions.", rawText);
            }
            return new ParsedReport(summary, topics, predictions, limitations, false, null);
        } catch (Exception e) {
            log.warn("Failed to parse structured report JSON: {}", e.getMessage());
            return malformed("Model returned malformed JSON.", rawText);
        }
    }

    private List<DiscussionTopic> parseTopics(JsonNode node) {
        if (!node.isArray()) {
            return List.of();
        }
        List<DiscussionTopic> result = new ArrayList<>();
        for (JsonNode item : node) {
            if (item.isObject()) {
                String title = textOrEmpty(item, "title");
                String summary = textOrEmpty(item, "summary");
                if (!title.isBlank() || !summary.isBlank()) {
                    result.add(new DiscussionTopic(title, summary, parseSources(item.path("sources"))));
                }
            }
        }
        return result;
    }

    private List<WeeklyPrediction> parsePredictions(JsonNode node) {
        if (!node.isArray()) {
            return List.of();
        }
        List<WeeklyPrediction> result = new ArrayList<>();
        for (JsonNode item : node) {
            if (item.isObject()) {
                String statement = textOrEmpty(item, "statement");
                String rationale = textOrEmpty(item, "rationale");
                if (!statement.isBlank() || !rationale.isBlank()) {
                    result.add(new WeeklyPrediction(statement, rationale, parseSources(item.path("supportingSources"))));
                }
            }
        }
        return result;
    }

    private List<SourceReference> parseSources(JsonNode node) {
        if (!node.isArray()) {
            return List.of();
        }
        List<SourceReference> sources = new ArrayList<>();
        for (JsonNode item : node) {
            if (item.isObject()) {
                sources.add(new SourceReference(
                        textOrEmpty(item, "id"),
                        textOrEmpty(item, "title"),
                        textOrEmpty(item, "url"),
                        parseInstant(textOrEmpty(item, "timestamp"))));
            } else if (item.isTextual() && !item.asText().isBlank()) {
                sources.add(new SourceReference("", "", item.asText().strip(), null));
            }
        }
        return sources;
    }

    private static Instant parseInstant(String value) {
        if (value.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static String stripCodeFences(String text) {
        if (!text.startsWith("```")) {
            return text;
        }
        int firstNewline = text.indexOf('\n');
        int lastFence = text.lastIndexOf("```");
        if (firstNewline > 0 && lastFence > firstNewline) {
            return text.substring(firstNewline + 1, lastFence).strip();
        }
        return text;
    }

    private static String textOrEmpty(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() ? value.asText().strip() : "";
    }

    private static ParsedReport malformed(String reason, String rawText) {
        String excerpt = rawText == null ? "" : rawText.substring(0, Math.min(rawText.length(), MAX_EXCERPT_LENGTH));
        return new ParsedReport("", List.of(), List.of(), reason, true, excerpt);
    }

    public record ParsedReport(
            String executiveSummary,
            List<DiscussionTopic> topics,
            List<WeeklyPrediction> predictions,
            String limitationsAndUncertainty,
            boolean malformed,
            String rawExcerpt) {
    }
}
