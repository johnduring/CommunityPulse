package com.communitypulse.retrieval;

/**
 * Snapshot of an indexing pass and overall corpus coverage.
 * {@code unindexed} equals {@code pendingDocuments + failedDocuments}.
 */
public record IndexingResult(
        int indexed,
        int failed,
        long unindexed,
        boolean aiConfigured,
        long totalDocuments,
        long indexedDocuments,
        long pendingDocuments,
        long failedDocuments,
        double coveragePercent) {

    public static IndexingResult of(int passIndexed, int passFailed, boolean aiConfigured,
                                    long indexedDocs, long pendingDocs, long failedDocs) {
        long total = indexedDocs + pendingDocs + failedDocs;
        double coverage = total == 0 ? 0.0 : Math.round((indexedDocs * 1000.0) / total) / 10.0;
        return new IndexingResult(
                passIndexed, passFailed, pendingDocs + failedDocs, aiConfigured,
                total, indexedDocs, pendingDocs, failedDocs, coverage);
    }
}
