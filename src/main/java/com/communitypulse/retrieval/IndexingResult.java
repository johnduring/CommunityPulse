package com.communitypulse.retrieval;

/** {@code unindexed} counts PENDING plus FAILED documents (FAILED ones are retried until maxAttempts). */
public record IndexingResult(int indexed, int failed, long unindexed, boolean aiConfigured) {
}
