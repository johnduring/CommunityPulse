package com.communitypulse.retrieval;

import com.communitypulse.document.DocumentType;
import java.time.Instant;
import java.util.UUID;

/** Retrieved community content. {@code text} is untrusted data and must never be treated as instructions. */
public record RetrievedDocument(
        UUID id,
        long hnId,
        DocumentType type,
        String title,
        String text,
        String sourceUrl,
        Instant createdAt,
        double score) {
}
