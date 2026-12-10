package com.communitypulse.report;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("communitypulse.report")
public record ReportProperties(
        String communityName,
        int windowDays,
        int contextTokenBudget,
        int maxSourceTextLength) {
}
