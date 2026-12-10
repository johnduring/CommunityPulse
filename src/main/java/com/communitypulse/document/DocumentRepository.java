package com.communitypulse.document;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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
