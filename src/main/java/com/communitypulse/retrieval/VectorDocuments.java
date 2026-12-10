package com.communitypulse.retrieval;

import com.communitypulse.document.CommunityDocument;
import com.communitypulse.document.DocumentType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.ai.document.Document;

/** Maps between stored discussions and vector-store documents, keeping source URL and timestamp as metadata. */
final class VectorDocuments {

    static final String HN_ID = "hn_id";
    static final String TYPE = "type";
    static final String TITLE = "title";
    static final String SOURCE_URL = "source_url";
    static final String CREATED_AT_EPOCH = "created_at_epoch";

    private VectorDocuments() {
    }

    static Document toVectorDocument(CommunityDocument doc) {
        return toVectorDocument(doc, null);
    }

    /** Contextualizes comments with their parent story title when available. */
    static Document toVectorDocument(CommunityDocument doc, String parentTitle) {
        String effectiveTitle = effectiveTitle(doc, parentTitle);
        Document.Builder builder = Document.builder()
                .id(doc.id().toString())
                .text(embeddedText(doc, parentTitle))
                .metadata(HN_ID, doc.hnId())
                .metadata(TYPE, doc.type().name())
                .metadata(SOURCE_URL, doc.sourceUrl())
                .metadata(CREATED_AT_EPOCH, doc.createdAt().getEpochSecond());
        if (effectiveTitle != null && !effectiveTitle.isBlank()) {
            builder.metadata(TITLE, effectiveTitle);
        }
        return builder.build();
    }

    static RetrievedDocument toRetrieved(Document doc) {
        Map<String, Object> metadata = doc.getMetadata();
        return new RetrievedDocument(
                UUID.fromString(doc.getId()),
                ((Number) metadata.get(HN_ID)).longValue(),
                DocumentType.valueOf((String) metadata.get(TYPE)),
                (String) metadata.get(TITLE),
                doc.getText(),
                (String) metadata.get(SOURCE_URL),
                Instant.ofEpochSecond(((Number) metadata.get(CREATED_AT_EPOCH)).longValue()),
                doc.getScore() == null ? 0.0 : doc.getScore());
    }

    private static String effectiveTitle(CommunityDocument doc, String parentTitle) {
        if (doc.title() != null && !doc.title().isBlank()) {
            return doc.title();
        }
        if (doc.type() == DocumentType.COMMENT && parentTitle != null && !parentTitle.isBlank()) {
            return "Comment on: " + parentTitle;
        }
        return null;
    }

    private static String embeddedText(CommunityDocument doc, String parentTitle) {
        if (doc.type() == DocumentType.COMMENT && parentTitle != null && !parentTitle.isBlank()) {
            return "Story: " + parentTitle + "\nComment: " + doc.body();
        }
        return Stream.of(doc.title(), doc.body())
                .filter(part -> part != null && !part.isBlank())
                .collect(Collectors.joining("\n"));
    }
}
