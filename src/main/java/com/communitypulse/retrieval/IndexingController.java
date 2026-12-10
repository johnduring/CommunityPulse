package com.communitypulse.retrieval;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/indexing")
class IndexingController {

    private final EmbeddingIndexer indexer;

    IndexingController(EmbeddingIndexer indexer) {
        this.indexer = indexer;
    }

    /** Manually retries unindexed documents (e.g. after a provider outage). */
    @PostMapping("/run")
    IndexingResult run() {
        return indexer.indexPending();
    }

    @GetMapping("/status")
    IndexingResult status() {
        return indexer.status();
    }
}
