package com.communitypulse.document;

import java.time.Instant;
import java.util.UUID;

/**
 * A cleaned Hacker News story or top-level comment.
 * {@code sourceUrl} and {@code createdAt} are preserved for citation and date filtering.
 */
public record CommunityDocument(
        UUID id,
        long hnId,
        DocumentType type,
        Long parentHnId,
        String title,
        String body,
        String author,
        String sourceUrl,
        String externalUrl,
        Integer points,
        Instant createdAt,
        String contentHash) {
}
