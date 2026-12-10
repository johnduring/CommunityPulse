package com.communitypulse.ingestion;

import java.net.http.HttpClient;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
class IngestionConfig {

    @Bean
    RestClient hackerNewsRestClient(RestClient.Builder builder, HackerNewsProperties props) {
        var httpClient = HttpClient.newBuilder().connectTimeout(props.timeout()).build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(props.timeout());
        return builder.baseUrl(props.baseUrl()).requestFactory(requestFactory).build();
    }

    /** Single thread: ingestion runs are serialized by design. */
    @Bean(destroyMethod = "shutdown")
    @Qualifier("ingestionExecutor")
    ExecutorService ingestionExecutor() {
        return Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "ingestion"));
    }

    /** Decouples post-ingestion vector indexing from the ingestion and scheduler threads. */
    @Bean(destroyMethod = "shutdown")
    @Qualifier("indexingExecutor")
    ExecutorService indexingExecutor() {
        return Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "indexing"));
    }
}
