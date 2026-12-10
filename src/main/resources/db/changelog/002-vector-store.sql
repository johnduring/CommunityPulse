--liquibase formatted sql

--changeset communitypulse:003-pgvector-extension
CREATE EXTENSION IF NOT EXISTS vector;

--changeset communitypulse:004-vector-store
-- Layout expected by Spring AI's PgVectorStore (initialize-schema is disabled; Liquibase owns the schema).
-- vector(1536) matches text-embedding-3-small; changing the embedding model requires a new migration and re-index.
CREATE TABLE vector_store (
    id        UUID PRIMARY KEY,
    content   TEXT,
    metadata  JSON,
    embedding vector(1536)
);
CREATE INDEX ix_vector_store_embedding ON vector_store USING hnsw (embedding vector_cosine_ops);

--changeset communitypulse:005-retrieval-tracking
ALTER TABLE community_document
    ADD COLUMN retrieval_count   INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN last_retrieved_at TIMESTAMPTZ;
