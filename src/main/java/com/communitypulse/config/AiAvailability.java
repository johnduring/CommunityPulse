package com.communitypulse.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Whether live OpenAI calls are possible. Spring AI refuses to start without an API key, so application.yml
 * supplies an inert placeholder; this class reads the real environment variable instead.
 */
@Component
public class AiAvailability {

    private final boolean configured;

    public AiAvailability(@Value("${OPENAI_API_KEY:}") String apiKey) {
        this.configured = !apiKey.isBlank();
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
