package com.communitypulse.retrieval;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("communitypulse.retrieval")
public record RetrievalProperties(
        List<String> queries,
        int topKPerQuery,
        int maxDocuments,
        double similarityThreshold) {
}
