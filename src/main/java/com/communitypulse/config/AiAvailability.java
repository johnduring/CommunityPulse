package com.communitypulse.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Whether live OpenAI calls are possible. Spring AI refuses to start without a non-blank API key, so
 * application.yml and docker-compose.yml supply the inert {@link #PLACEHOLDER} value in demo mode;
 * this class treats both blank values and the placeholder as unconfigured.
 */
@Component
public class AiAvailability {

    public static final String PLACEHOLDER = "not-configured";

    private final boolean configured;

    public AiAvailability(@Value("${OPENAI_API_KEY:}") String apiKey) {
        String trimmed = apiKey == null ? "" : apiKey.strip();
        this.configured = !trimmed.isBlank() && !PLACEHOLDER.equals(trimmed);
    }

    public boolean isConfigured() {
        return configured;
    }

    public void requireConfigured() {
        if (!configured) {
            throw new AiNotConfiguredException();
        }
    }
}
