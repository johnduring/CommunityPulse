package com.communitypulse.ingestion;

/** Published after every ingestion run (successful or not) so that unindexed documents get embedded. */
public record IngestionFinishedEvent(IngestionRun run) {
}
