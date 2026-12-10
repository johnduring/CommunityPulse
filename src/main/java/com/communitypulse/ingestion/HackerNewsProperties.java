package com.communitypulse.ingestion;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("communitypulse.hackernews")
public record HackerNewsProperties(String baseUrl, Duration timeout, int maxAttempts, Duration retryBackoff) {
}
