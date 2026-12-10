--liquibase formatted sql

--changeset communitypulse:001-community-document
CREATE TABLE community_document (
    id             UUID PRIMARY KEY,
    hn_id          BIGINT       NOT NULL,
    type           VARCHAR(16)  NOT NULL,
    parent_hn_id   BIGINT,
    title          TEXT,
    body           TEXT         NOT NULL,
    author         VARCHAR(128),
    source_url     TEXT         NOT NULL,
    external_url   TEXT,
    points         INTEGER,
    created_at     TIMESTAMPTZ  NOT NULL,
    ingested_at    TIMESTAMPTZ  NOT NULL,
    content_hash   CHAR(64)     NOT NULL,
    index_status   VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    index_attempts INTEGER      NOT NULL DEFAULT 0,
    index_error    TEXT,
    indexed_at     TIMESTAMPTZ,
    CONSTRAINT uq_document_hn_id UNIQUE (hn_id),
    CONSTRAINT uq_document_content_hash UNIQUE (content_hash),
    CONSTRAINT ck_document_type CHECK (type IN ('STORY', 'COMMENT')),
    CONSTRAINT ck_document_index_status CHECK (index_status IN ('PENDING', 'INDEXED', 'FAILED'))
);
CREATE INDEX ix_document_created_at ON community_document (created_at);
CREATE INDEX ix_document_unindexed ON community_document (index_status) WHERE index_status <> 'INDEXED';

--changeset communitypulse:002-ingestion-run
CREATE TABLE ingestion_run (
    id          BIGSERIAL PRIMARY KEY,
    status      VARCHAR(16)  NOT NULL,
    started_at  TIMESTAMPTZ  NOT NULL,
    finished_at TIMESTAMPTZ,
    fetched     INTEGER      NOT NULL DEFAULT 0,
    stored      INTEGER      NOT NULL DEFAULT 0,
    duplicates  INTEGER      NOT NULL DEFAULT 0,
    skipped     INTEGER      NOT NULL DEFAULT 0,
    error       TEXT,
    CONSTRAINT ck_ingestion_run_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED'))
);
