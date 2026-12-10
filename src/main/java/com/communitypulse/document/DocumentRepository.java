package com.communitypulse.document;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class DocumentRepository {

    private static final String INSERT_IF_NEW = """
            INSERT INTO community_document
                (id, hn_id, type, parent_hn_id, title, body, author, source_url, external_url,
                 points, created_at, ingested_at, content_hash)
            VALUES
                (:id, :hnId, :type, :parentHnId, :title, :body, :author, :sourceUrl, :externalUrl,
                 :points, :createdAt, :ingestedAt, :contentHash)
            ON CONFLICT DO NOTHING
            """;

    private static final int MAX_ERROR_LENGTH = 500;

    private final JdbcClient jdbc;

    public DocumentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Stores the document as PENDING unless its HN id or content hash already exists. */
    public boolean insertIfNew(CommunityDocument doc, Instant ingestedAt) {
        return jdbc.sql(INSERT_IF_NEW)
                .param("id", doc.id())
                .param("hnId", doc.hnId())
                .param("type", doc.type().name())
                .param("parentHnId", doc.parentHnId())
                .param("title", doc.title())
                .param("body", doc.body())
                .param("author", doc.author())
                .param("sourceUrl", doc.sourceUrl())
                .param("externalUrl", doc.externalUrl())
                .param("points", doc.points())
                .param("createdAt", toOffset(doc.createdAt()))
                .param("ingestedAt", toOffset(ingestedAt))
                .param("contentHash", doc.contentHash())
                .update() == 1;
    }

    public Optional<CommunityDocument> findByHnId(long hnId) {
        return jdbc.sql("SELECT * FROM community_document WHERE hn_id = :hnId")
                .param("hnId", hnId)
                .query(DocumentRepository::mapRow)
                .optional();
    }

    public long countByIndexStatus(IndexStatus status) {
        return jdbc.sql("SELECT count(*) FROM community_document WHERE index_status = :status")
                .param("status", status.name())
                .query(Long.class)
                .single();
    }

    /** Looks up titles for parent stories so comment embeddings can include thread context. */
    public Map<Long, String> findTitlesByHnIds(Collection<Long> hnIds) {
        if (hnIds == null || hnIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> titles = new HashMap<>();
        jdbc.sql("SELECT hn_id, title FROM community_document WHERE hn_id IN (:hnIds) AND title IS NOT NULL")
                .param("hnIds", hnIds)
                .query(rs -> {
                    titles.put(rs.getLong("hn_id"), rs.getString("title"));
                });
        return titles;
    }

    /** PENDING documents, plus FAILED ones that still have retry attempts left. Newest first. */
    public List<CommunityDocument> findIndexable(int maxAttempts, int limit) {
        return jdbc.sql("""
                        SELECT * FROM community_document
                         WHERE index_status = 'PENDING' OR (index_status = 'FAILED' AND index_attempts < :maxAttempts)
                         ORDER BY created_at DESC
                         LIMIT :limit
                        """)
                .param("maxAttempts", maxAttempts)
                .param("limit", limit)
                .query(DocumentRepository::mapRow)
                .list();
    }

    public void markIndexed(Collection<UUID> ids, Instant indexedAt) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        jdbc.sql("""
                        UPDATE community_document
                           SET index_status = 'INDEXED', indexed_at = :indexedAt, index_error = NULL
                         WHERE id IN (:ids)
                        """)
                .param("indexedAt", toOffset(indexedAt))
                .param("ids", ids)
                .update();
    }

    public void markFailed(UUID id, String error) {
        jdbc.sql("""
                        UPDATE community_document
                           SET index_status = 'FAILED', index_attempts = index_attempts + 1, index_error = :error
                         WHERE id = :id
                        """)
                .param("error", truncate(error))
                .param("id", id)
                .update();
    }

    public void incrementRetrievalCount(Collection<UUID> ids, Instant retrievedAt) {
        if (ids.isEmpty()) {
            return;
        }
        jdbc.sql("""
                        UPDATE community_document
                           SET retrieval_count = retrieval_count + 1, last_retrieved_at = :retrievedAt
                         WHERE id IN (:ids)
                        """)
                .param("retrievedAt", toOffset(retrievedAt))
                .param("ids", ids)
                .update();
    }

    public List<FrequentlyRetrieved> findMostRetrieved(int limit) {
        return jdbc.sql("""
                        SELECT hn_id, type, COALESCE(title, left(body, 120)) AS label, source_url,
                               retrieval_count, last_retrieved_at
                          FROM community_document
                         WHERE retrieval_count > 0
                         ORDER BY retrieval_count DESC, last_retrieved_at DESC
                         LIMIT :limit
                        """)
                .param("limit", limit)
                .query((rs, row) -> new FrequentlyRetrieved(
                        rs.getLong("hn_id"),
                        DocumentType.valueOf(rs.getString("type")),
                        rs.getString("label"),
                        rs.getString("source_url"),
                        rs.getInt("retrieval_count"),
                        rs.getObject("last_retrieved_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    private static String truncate(String text) {
        String value = text == null ? "Unknown error" : text;
        return value.substring(0, Math.min(value.length(), MAX_ERROR_LENGTH));
    }

    private static OffsetDateTime toOffset(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    private static CommunityDocument mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new CommunityDocument(
                rs.getObject("id", UUID.class),
                rs.getLong("hn_id"),
                DocumentType.valueOf(rs.getString("type")),
                rs.getObject("parent_hn_id", Long.class),
                rs.getString("title"),
                rs.getString("body"),
                rs.getString("author"),
                rs.getString("source_url"),
                rs.getString("external_url"),
                rs.getObject("points", Integer.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                rs.getString("content_hash").strip());
    }
}
