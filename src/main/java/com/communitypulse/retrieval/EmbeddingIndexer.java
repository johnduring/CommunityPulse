package com.communitypulse.retrieval;

import com.communitypulse.config.AiAvailability;
import com.communitypulse.document.CommunityDocument;
import com.communitypulse.document.DocumentRepository;
import com.communitypulse.document.IndexStatus;
import com.communitypulse.ingestion.IngestionFinishedEvent;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Embeds PENDING (and retriable FAILED) documents into the vector store.
 * The vector write is an upsert by document id, so a crash between the write and the status update is
 * harmless: the document is simply indexed again. Failures never lose a document; they stay retriable
 * until {@code maxAttempts} is reached.
 */
@Service
public class EmbeddingIndexer {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingIndexer.class);

    private final ReentrantLock lock = new ReentrantLock();
    private final VectorStore vectorStore;
    private final DocumentRepository documents;
    private final IndexingProperties properties;
    private final AiAvailability ai;
    private final Clock clock;

    public EmbeddingIndexer(VectorStore vectorStore, DocumentRepository documents, IndexingProperties properties,
                            AiAvailability ai, Clock clock) {
        this.vectorStore = vectorStore;
        this.documents = documents;
        this.properties = properties;
        this.ai = ai;
        this.clock = clock;
    }

    @EventListener
    void onIngestionFinished(IngestionFinishedEvent event) {
        try {
            indexPending();
        } catch (RuntimeException e) {
            log.error("Indexing after ingestion failed", e);
        }
    }

    /** Indexes one bounded pass. Without an API key, or while another pass runs, nothing is attempted. */
    public IndexingResult indexPending() {
        if (!ai.isConfigured()) {
            log.info("Skipping indexing: OPENAI_API_KEY is not configured");
            return status(0, 0);
        }
        if (!lock.tryLock()) {
            log.info("Skipping indexing: another pass is running");
            return status(0, 0);
        }
        try {
            return indexAll();
        } finally {
            lock.unlock();
        }
    }

    public IndexingResult status() {
        return status(0, 0);
    }

    private IndexingResult indexAll() {
        int indexed = 0;
        int failed = 0;
        List<CommunityDocument> candidates = documents.findIndexable(properties.maxAttempts(), properties.maxPerRun());
        for (List<CommunityDocument> batch : partition(candidates)) {
            int batchIndexed = indexBatch(batch);
            indexed += batchIndexed;
            failed += batch.size() - batchIndexed;
            if (batchIndexed == 0) {
                log.warn("Stopping indexing pass: a whole batch failed (likely a provider or credential problem)");
                break;
            }
        }
        return status(indexed, failed);
    }

    private int indexBatch(List<CommunityDocument> batch) {
        Map<Long, String> parentTitles = loadParentTitles(batch);
        try {
            vectorStore.add(batch.stream()
                    .map(doc -> VectorDocuments.toVectorDocument(doc, parentTitle(doc, parentTitles)))
                    .toList());
            documents.markIndexed(batch.stream().map(CommunityDocument::id).toList(), clock.instant());
            return batch.size();
        } catch (RuntimeException e) {
            log.warn("Batch embedding failed, retrying documents individually: {}", e.getMessage());
            return (int) batch.stream().filter(doc -> indexOne(doc, parentTitle(doc, parentTitles))).count();
        }
    }

    private static String parentTitle(CommunityDocument doc, Map<Long, String> parentTitles) {
        return doc.parentHnId() == null ? null : parentTitles.get(doc.parentHnId());
    }

    private boolean indexOne(CommunityDocument doc, String parentTitle) {
        try {
            vectorStore.add(List.of(VectorDocuments.toVectorDocument(doc, parentTitle)));
            documents.markIndexed(List.of(doc.id()), clock.instant());
            return true;
        } catch (RuntimeException e) {
            log.warn("Embedding failed for document {}: {}", doc.id(), e.getMessage());
            documents.markFailed(doc.id(), e.getMessage());
            return false;
        }
    }

    private Map<Long, String> loadParentTitles(List<CommunityDocument> batch) {
        Set<Long> parentIds = batch.stream()
                .map(CommunityDocument::parentHnId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        return parentIds.isEmpty() ? Map.of() : documents.findTitlesByHnIds(parentIds);
    }

    private List<List<CommunityDocument>> partition(List<CommunityDocument> candidates) {
        int size = properties.batchSize();
        return IntStream.range(0, (candidates.size() + size - 1) / size)
                .mapToObj(i -> candidates.subList(i * size, Math.min(candidates.size(), (i + 1) * size)))
                .toList();
    }

    private IndexingResult status(int indexed, int failed) {
        long indexedDocs = documents.countByIndexStatus(IndexStatus.INDEXED);
        long pendingDocs = documents.countByIndexStatus(IndexStatus.PENDING);
        long failedDocs = documents.countByIndexStatus(IndexStatus.FAILED);
        return IndexingResult.of(indexed, failed, ai.isConfigured(), indexedDocs, pendingDocs, failedDocs);
    }
}
