package com.communitypulse.ingestion;

public record IngestionCounts(int fetched, int stored, int duplicates, int skipped, int failedFetches) {
}
