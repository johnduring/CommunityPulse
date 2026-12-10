package com.communitypulse.document;

/** Embedding lifecycle. PENDING and FAILED documents remain eligible for (re)indexing. */
public enum IndexStatus {
    PENDING,
    INDEXED,
    FAILED
}
