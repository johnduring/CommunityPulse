package com.communitypulse.retrieval;

import com.communitypulse.document.DocumentRepository;
import com.communitypulse.document.FrequentlyRetrieved;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/documents")
class RetrievalController {

    private static final int DEFAULT_WINDOW_DAYS = 7;
    private static final int MAX_LIMIT = 50;
    private static final int MAX_QUERY_LENGTH = 500;

    private final SemanticRetriever retriever;
    private final DocumentRepository documents;
    private final Clock clock;

    RetrievalController(SemanticRetriever retriever, DocumentRepository documents, Clock clock) {
        this.retriever = retriever;
        this.documents = documents;
        this.clock = clock;
    }

    @GetMapping("/search")
    List<RetrievedDocument> search(
            @RequestParam String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "10") int limit) {
        if (q.isBlank()) {
            throw badRequest("Query 'q' must not be blank");
        }
        if (q.length() > MAX_QUERY_LENGTH) {
            throw badRequest("Query 'q' must not exceed " + MAX_QUERY_LENGTH + " characters");
        }
        return retriever.search(q, resolveRange(from, to), clamp(limit));
    }

    @GetMapping("/top-retrieved")
    List<FrequentlyRetrieved> topRetrieved(@RequestParam(defaultValue = "10") int limit) {
        return documents.findMostRetrieved(clamp(limit));
    }

    private DateRange resolveRange(Instant from, Instant to) {
        DateRange defaults = DateRange.lastDays(DEFAULT_WINDOW_DAYS, clock);
        try {
            return new DateRange(from == null ? defaults.from() : from, to == null ? defaults.to() : to);
        } catch (IllegalArgumentException e) {
            throw badRequest(e.getMessage());
        }
    }

    private static int clamp(int limit) {
        return Math.max(1, Math.min(limit, MAX_LIMIT));
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
