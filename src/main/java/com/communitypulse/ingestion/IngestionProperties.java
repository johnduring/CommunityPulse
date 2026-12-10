package com.communitypulse.ingestion;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("communitypulse.ingestion")
public record IngestionProperties(
        int windowDays,
        int minPoints,
        int maxStoriesPerDay,
        int maxCommentsPerStory,
        int minCommentLength,
        int maxTextLength) {
}
