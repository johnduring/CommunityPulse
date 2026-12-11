package com.communitypulse.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AiAvailabilityTest {

    @Test
    void treatsBlankNullAndPlaceholderAsUnconfigured() {
        assertThat(new AiAvailability(null).isConfigured()).isFalse();
        assertThat(new AiAvailability("").isConfigured()).isFalse();
        assertThat(new AiAvailability("   ").isConfigured()).isFalse();
        assertThat(new AiAvailability(AiAvailability.PLACEHOLDER).isConfigured()).isFalse();
        assertThatThrownBy(() -> new AiAvailability(AiAvailability.PLACEHOLDER).requireConfigured())
                .isInstanceOf(AiNotConfiguredException.class);
    }

    @Test
    void treatsNonPlaceholderKeyAsConfigured() {
        var ai = new AiAvailability("sk-live-key");
        assertThat(ai.isConfigured()).isTrue();
        ai.requireConfigured();
    }
}
