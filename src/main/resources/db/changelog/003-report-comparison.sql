--liquibase formatted sql

--changeset communitypulse:006-report-comparison
CREATE TABLE report_comparison (
    id           UUID PRIMARY KEY,
    generated_at TIMESTAMPTZ NOT NULL,
    demo_mode    BOOLEAN     NOT NULL DEFAULT FALSE,
    payload      JSONB       NOT NULL
);
CREATE INDEX ix_report_comparison_generated_at ON report_comparison (generated_at DESC);
