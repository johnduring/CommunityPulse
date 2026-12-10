package com.communitypulse.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;

/** Applies bounded connect/read timeouts to Spring AI's OpenAI RestClient calls. */
@Configuration
public class AiHttpConfig {

    @Bean
    RestClientCustomizer aiRestClientTimeouts(
            @Value("${communitypulse.ai.connect-timeout:10s}") Duration connectTimeout,
            @Value("${communitypulse.ai.read-timeout:60s}") Duration readTimeout) {
        return builder -> {
            var httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
            var requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(readTimeout);
            builder.requestFactory(requestFactory);
        };
    }
}
