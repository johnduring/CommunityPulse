--liquibase formatted sql

--changeset communitypulse:007-ingestion-partial-status
ALTER TABLE ingestion_run
    ADD COLUMN failed_fetches INTEGER NOT NULL DEFAULT 0;

ALTER TABLE ingestion_run
    DROP CONSTRAINT ck_ingestion_run_status;

ALTER TABLE ingestion_run
    ADD CONSTRAINT ck_ingestion_run_status CHECK (status IN ('RUNNING', 'SUCCEEDED', 'PARTIAL', 'FAILED'));
