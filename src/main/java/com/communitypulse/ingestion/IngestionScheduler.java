package com.communitypulse.ingestion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "communitypulse.ingestion", name = "schedule-enabled", havingValue = "true")
class IngestionScheduler {

    private static final Logger log = LoggerFactory.getLogger(IngestionScheduler.class);

    private final IngestionService service;

    IngestionScheduler(IngestionService service) {
        this.service = service;
    }

    @Scheduled(cron = "${communitypulse.ingestion.cron}")
    void ingest() {
        try {
            service.runNow();
        } catch (IngestionInProgressException e) {
            log.info("Scheduled ingestion skipped: a run is already in progress");
        }
    }
}
