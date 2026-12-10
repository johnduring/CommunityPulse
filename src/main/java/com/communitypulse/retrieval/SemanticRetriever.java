package com.communitypulse.retrieval;

import com.communitypulse.config.AiAvailability;
import com.communitypulse.config.AiProviderException;
import com.communitypulse.document.DocumentRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Service;

/** Semantic search over indexed discussions. Every query is restricted to a {@link DateRange}. */
@Service
public class SemanticRetriever {

    private static final Logger log = LoggerFactory.getLogger(SemanticRetriever.class);

    private final VectorStore vectorStore;
    private final DocumentRepository documents;
    private final RetrievalProperties properties;
    private final AiAvailability ai;
    private final Clock clock;

    public SemanticRetriever(VectorStore vectorStore, DocumentRepository documents, RetrievalProperties properties,
                             AiAvailability ai, Clock clock) {
        this.vectorStore = vectorStore;
        this.documents = documents;
        this.properties = properties;
        this.ai = ai;
        this.clock = clock;
    }

    /** Ad-hoc search; does not count towards retrieval frequency. */
    public List<RetrievedDocument> search(String query, DateRange range, int limit) {
        ai.requireConfigured();
        SearchRequest request = SearchRequest.builder()
                .query(query)
                .topK(limit)
                .similarityThreshold(properties.similarityThreshold())
                .filterExpression(withinRange(range))
                .build();
        try {
            return vectorStore.similaritySearch(request).stream().map(VectorDocuments::toRetrieved).toList();
        } catch (RuntimeException e) {
            log.error("Semantic search failed: {}", e.getMessage());
            throw new AiProviderException("Semantic retrieval failed due to AI or vector store error", e);
        }
    }

    /**
     * Runs every configured topic query, interleaves results rank by rank so the cap treats topics fairly,
     * deduplicates by document (keeping the best score) and records the selection for retrieval statistics.
     */
    public List<RetrievedDocument> retrieveDiverse(DateRange range) {
        List<List<RetrievedDocument>> perQuery = properties.queries().stream()
                .map(query -> search(query, range, properties.topKPerQuery()))
                .toList();
        List<RetrievedDocument> selected = deduplicate(interleave(perQuery)).stream()
                .limit(properties.maxDocuments())
                .toList();
        documents.incrementRetrievalCount(selected.stream().map(RetrievedDocument::id).toList(), clock.instant());
        return selected;
    }

    private static Filter.Expression withinRange(DateRange range) {
        var b = new FilterExpressionBuilder();
        return b.and(
                b.gte(VectorDocuments.CREATED_AT_EPOCH, range.from().getEpochSecond()),
                b.lte(VectorDocuments.CREATED_AT_EPOCH, range.to().getEpochSecond())).build();
    }

    private static List<RetrievedDocument> interleave(List<List<RetrievedDocument>> perQuery) {
        int longest = perQuery.stream().mapToInt(List::size).max().orElse(0);
        List<RetrievedDocument> interleaved = new ArrayList<>();
        for (int rank = 0; rank < longest; rank++) {
            for (List<RetrievedDocument> results : perQuery) {
                if (rank < results.size()) {
                    interleaved.add(results.get(rank));
                }
            }
        }
        return interleaved;
    }

    private static List<RetrievedDocument> deduplicate(List<RetrievedDocument> candidates) {
        Map<UUID, RetrievedDocument> byId = new LinkedHashMap<>();
        candidates.forEach(doc -> byId.merge(doc.id(), doc, (a, b) -> a.score() >= b.score() ? a : b));
        return List.copyOf(byId.values());
    }
}
