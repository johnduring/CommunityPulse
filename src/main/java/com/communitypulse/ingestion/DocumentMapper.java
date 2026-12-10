package com.communitypulse.ingestion;

import com.communitypulse.document.CommunityDocument;
import com.communitypulse.document.ContentHasher;
import com.communitypulse.document.DocumentType;
import com.communitypulse.ingestion.AlgoliaSearchResponse.AlgoliaHit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Turns raw Algolia hits into cleaned documents; returns empty for hits not worth indexing. */
@Component
class DocumentMapper {

    private static final String ITEM_URL = "https://news.ycombinator.com/item?id=";

    private final TextCleaner cleaner;
    private final IngestionProperties properties;

    DocumentMapper(TextCleaner cleaner, IngestionProperties properties) {
        this.cleaner = cleaner;
        this.properties = properties;
    }

    Optional<CommunityDocument> toStory(AlgoliaHit hit) {
        String title = cleaner.clean(hit.title());
        if (title.isBlank()) {
            return Optional.empty();
        }
        String body = cleaner.clean(hit.storyText());
        return Optional.of(build(hit, DocumentType.STORY, null, title, body, title + " " + body));
    }

    Optional<CommunityDocument> toComment(AlgoliaHit hit, long storyId) {
        String body = cleaner.clean(hit.commentText());
        if (body.length() < properties.minCommentLength()) {
            return Optional.empty();
        }
        return Optional.of(build(hit, DocumentType.COMMENT, storyId, null, body, body));
    }

    private CommunityDocument build(AlgoliaHit hit, DocumentType type, Long parentHnId,
                                    String title, String body, String hashedContent) {
        return new CommunityDocument(
                UUID.randomUUID(),
                hit.id(),
                type,
                parentHnId,
                title,
                body,
                hit.author(),
                ITEM_URL + hit.id(),
                hit.url(),
                hit.points(),
                hit.createdAt(),
                ContentHasher.sha256(hashedContent.strip()));
    }
}
