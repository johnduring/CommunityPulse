package com.communitypulse.retrieval;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("communitypulse.indexing")
public record IndexingProperties(int batchSize, int maxAttempts, int maxPerRun) {
}
