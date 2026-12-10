package com.communitypulse.document;

import java.time.Instant;

/** How often a discussion was selected as RAG context. */
public record FrequentlyRetrieved(
        long hnId,
        DocumentType type,
        String label,
        String sourceUrl,
        int retrievalCount,
        Instant lastRetrievedAt) {
}
