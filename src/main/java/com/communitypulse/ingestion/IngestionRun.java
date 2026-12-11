package com.communitypulse.ingestion;

import java.time.Instant;

public record IngestionRun(
        Long id,
        Status status,
        Instant startedAt,
        Instant finishedAt,
        int fetched,
        int stored,
        int duplicates,
        int skipped,
        int failedFetches,
        String error) {

    private static final int MAX_ERROR_LENGTH = 500;

    public enum Status {
        RUNNING,
        SUCCEEDED,
        PARTIAL,
        FAILED
    }

    public static IngestionRun started(Long id, Instant startedAt) {
        return new IngestionRun(id, Status.RUNNING, startedAt, null, 0, 0, 0, 0, 0, null);
    }

    public IngestionRun completed(Instant finishedAt, IngestionCounts counts) {
        Status finalStatus = counts.failedFetches() > 0 ? Status.PARTIAL : Status.SUCCEEDED;
        return new IngestionRun(id, finalStatus, startedAt, finishedAt,
                counts.fetched(), counts.stored(), counts.duplicates(), counts.skipped(), counts.failedFetches(), null);
    }

    public IngestionRun failed(Instant finishedAt, String message) {
        String error = message == null ? "Unknown error" : message.substring(0, Math.min(message.length(), MAX_ERROR_LENGTH));
        return new IngestionRun(id, Status.FAILED, startedAt, finishedAt,
                fetched, stored, duplicates, skipped, failedFetches, error);
    }
}
